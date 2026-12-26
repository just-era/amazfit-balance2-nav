package id.amazfit.navcompanion

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.util.LruCache
import org.osmdroid.util.GeoPoint
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.*

object NavMapRenderer {

    private const val WIDTH = 360
    private const val HEIGHT = 360
    private const val TILE_SIZE = 256
    private const val USER_AGENT = "AmazfitNav/3.1 (+https://github.com/just-era/amazfit-balance2-nav)"

    @Volatile private var cacheDir: File? = null
    private val tileCache = object : LruCache<String, Bitmap>(72) {}
    private val cancelDownload = AtomicBoolean(false)
    private val networkPermits = Semaphore(6, true)
    private val osmBlockedUntilMs = AtomicLong(0L)
    private val cartoHosts = arrayOf("a", "b", "c", "d")
    private val loadedTilesCount = AtomicInteger(0)
    @Volatile private var lastFetchError: String = ""

    fun init(context: Context) {
        val dir = File(context.filesDir, "offline_tiles")
        if (!dir.exists()) dir.mkdirs()
        cacheDir = dir
    }

    fun getLoadedTileCount(): Int = loadedTilesCount.get()

    fun getLastFetchError(): String = lastFetchError

    private fun isValidImage(bytes: ByteArray?): Boolean {
        if (bytes == null || bytes.size < 100) return false
        val isPng = bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte()
        val isJpeg = bytes[0] == 0xFF.toByte() &&
            bytes[1] == 0xD8.toByte() &&
            bytes[2] == 0xFF.toByte()
        return isPng || isJpeg
    }

    fun createDarkMapColorFilter(): ColorMatrixColorFilter {
        val invert = ColorMatrix(
            floatArrayOf(
                -0.88f, 0f, 0f, 0f, 235f,
                0f, -0.88f, 0f, 0f, 240f,
                0f, 0f, -0.85f, 0f, 248f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        val hueShift = ColorMatrix(
            floatArrayOf(
                0.78f, 0.14f, 0.08f, 0f, -12f,
                0.08f, 0.84f, 0.08f, 0f, -6f,
                0.08f, 0.14f, 0.90f, 0f, 6f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        invert.postConcat(hueShift)
        return ColorMatrixColorFilter(invert)
    }

    private fun latLonToWorldPx(lat: Double, lon: Double, zoom: Int): Pair<Double, Double> {
        val n = (1 shl zoom).toDouble()
        val x = (lon + 180.0) / 360.0 * n * TILE_SIZE
        val latRad = Math.toRadians(lat.coerceIn(-85.0511, 85.0511))
        val y = (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n * TILE_SIZE
        return x to y
    }

    fun latLonToTile(lat: Double, lon: Double, zoom: Int): Pair<Int, Int> {
        val (wx, wy) = latLonToWorldPx(lat, lon, zoom)
        return floor(wx / TILE_SIZE).toInt() to floor(wy / TILE_SIZE).toInt()
    }

    private fun tileDiskFile(z: Int, x: Int, y: Int): File? {
        val root = cacheDir ?: return null
        return File(root, "$z/$x/$y.png")
    }

    private fun fetchTileFromUrl(urlStr: String, isPrimaryOsm: Boolean): ByteArray? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "image/png,image/jpeg,image/*;q=0.9,*/*;q=0.8")
                connectTimeout = 4500
                readTimeout = 6000
            }
            val code = conn.responseCode
            if (code in 200..299) {
                val bytes = conn.inputStream.use { it.readBytes() }
                if (isValidImage(bytes)) {
                    lastFetchError = ""
                    bytes
                } else {
                    lastFetchError = "Invalid image (${bytes.size}B)"
                    null
                }
            } else {
                lastFetchError = "HTTP $code"
                if (isPrimaryOsm && (code == 403 || code == 429 || code == 418)) {
                    osmBlockedUntilMs.set(System.currentTimeMillis() + 5 * 60_000L)
                }
                null
            }
        } catch (e: Exception) {
            lastFetchError = e.javaClass.simpleName + ": " + (e.message?.take(40) ?: "")
            null
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Reads tile bytes from persistent disk cache first; if missing, fetches from 4 public mirrors and caches on disk.
     * Shared directly in-process by BOTH the phone map (SharedTileModuleProvider) and the Watch map renderer!
     */
    fun getOrFetchTileBytes(z: Int, x: Int, y: Int, allowNetwork: Boolean = true): ByteArray? {
        val maxTile = 1 shl z
        if (y < 0 || y >= maxTile) return null
        val wrappedX = ((x % maxTile) + maxTile) % maxTile

        val file = tileDiskFile(z, wrappedX, y)
        if (file != null && file.exists() && file.length() > 100) {
            try {
                val cached = file.readBytes()
                if (isValidImage(cached)) {
                    loadedTilesCount.incrementAndGet()
                    return cached
                }
                file.delete()
            } catch (_: Exception) {
            }
        }

        if (!allowNetwork) return null

        val cartoSub = cartoHosts[(wrappedX + y) and 3]
        val now = System.currentTimeMillis()
        val candidates = mutableListOf<Pair<String, Boolean>>()
        if (now >= osmBlockedUntilMs.get()) {
            candidates.add("https://tile.openstreetmap.org/$z/$wrappedX/$y.png" to true)
        }
        candidates.add("https://$cartoSub.basemaps.cartocdn.com/rastertiles/voyager/$z/$wrappedX/$y.png" to false)
        candidates.add("https://tile.openstreetmap.de/$z/$wrappedX/$y.png" to false)
        candidates.add("https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/$z/$y/$wrappedX" to false)

        var acquired = false
        return try {
            networkPermits.acquire()
            acquired = true
            for ((urlStr, isOsm) in candidates) {
                val bytes = fetchTileFromUrl(urlStr, isOsm)
                if (bytes != null) {
                    if (file != null) {
                        try {
                            file.parentFile?.mkdirs()
                            file.writeBytes(bytes)
                        } catch (_: Exception) {
                        }
                    }
                    loadedTilesCount.incrementAndGet()
                    return bytes
                }
            }
            null
        } catch (e: Exception) {
            lastFetchError = e.javaClass.simpleName
            null
        } finally {
            if (acquired) networkPermits.release()
        }
    }

    private fun fetchTileBitmap(z: Int, x: Int, y: Int): Bitmap? {
        val maxTile = 1 shl z
        if (y < 0 || y >= maxTile) return null
        val wrappedX = ((x % maxTile) + maxTile) % maxTile
        val key = "$z/$wrappedX/$y"

        synchronized(tileCache) {
            tileCache.get(key)?.let { return it }
        }

        val bytes = getOrFetchTileBytes(z, wrappedX, y, allowNetwork = true) ?: return null
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        synchronized(tileCache) { tileCache.put(key, bmp) }
        return bmp
    }

    /**
     * Downloads offline map tiles for a radius around a center point (zooms 14..16)
     * or along a route geometry (zooms 15..16).
     */
    fun downloadOfflineArea(
        center: GeoPoint,
        radiusKm: Double = 3.5,
        zooms: List<Int> = listOf(14, 15, 16),
        onProgress: (done: Int, total: Int) -> Unit
    ): Pair<Int, Int> {
        cancelDownload.set(false)
        val latDelta = radiusKm / 111.0
        val lonDelta = radiusKm / (111.0 * cos(Math.toRadians(center.latitude)).coerceAtLeast(0.2))
        val tiles = LinkedHashSet<Triple<Int, Int, Int>>()

        for (z in zooms) {
            val (xMin, yMax) = latLonToTile(center.latitude - latDelta, center.longitude - lonDelta, z)
            val (xMax, yMin) = latLonToTile(center.latitude + latDelta, center.longitude + lonDelta, z)
            for (tx in min(xMin, xMax)..max(xMin, xMax)) {
                for (ty in min(yMin, yMax)..max(yMin, yMax)) {
                    tiles.add(Triple(z, tx, ty))
                }
            }
        }
        return downloadTileSet(tiles.toList(), onProgress)
    }

    fun downloadOfflineRoute(
        route: List<GeoPoint>,
        zooms: List<Int> = listOf(15, 16),
        onProgress: (done: Int, total: Int) -> Unit
    ): Pair<Int, Int> {
        cancelDownload.set(false)
        val tiles = LinkedHashSet<Triple<Int, Int, Int>>()
        val step = max(1, route.size / 120)
        for (i in route.indices step step) {
            val pt = route[i]
            for (z in zooms) {
                val (cx, cy) = latLonToTile(pt.latitude, pt.longitude, z)
                for (dx in -1..1) {
                    for (dy in -1..1) {
                        tiles.add(Triple(z, cx + dx, cy + dy))
                    }
                }
            }
        }
        return downloadTileSet(tiles.toList().take(320), onProgress)
    }

    private fun downloadTileSet(
        tiles: List<Triple<Int, Int, Int>>,
        onProgress: (done: Int, total: Int) -> Unit
    ): Pair<Int, Int> {
        val total = tiles.size
        var done = 0
        var ok = 0
        onProgress(0, total)
        for ((z, x, y) in tiles) {
            if (cancelDownload.get()) break
            val file = tileDiskFile(z, x, y)
            val existed = file != null && file.exists() && file.length() > 100
            val bytes = getOrFetchTileBytes(z, x, y, allowNetwork = true)
            if (bytes != null) ok++
            done++
            onProgress(done, total)
            if (!existed) {
                // Be polite to public OSM tile servers
                try { Thread.sleep(70L) } catch (_: Exception) {}
            }
        }
        return ok to total
    }

    fun cancelOfflineDownload() {
        cancelDownload.set(true)
    }

    fun getOfflineCacheStats(): Pair<Int, Double> {
        val root = cacheDir ?: return 0 to 0.0
        var count = 0
        var bytes = 0L
        root.walkTopDown().forEach { f ->
            if (f.isFile && f.name.endsWith(".png")) {
                count++
                bytes += f.length()
            }
        }
        return count to (bytes / (1024.0 * 1024.0))
    }

    fun clearOfflineCache() {
        synchronized(tileCache) { tileCache.evictAll() }
        cacheDir?.deleteRecursively()
        cacheDir?.mkdirs()
    }

    fun renderMapPng(
        userPos: GeoPoint,
        headingDeg: Double,
        route: List<GeoPoint>?,
        zoom: Int = 16,
        darkMode: Boolean = true,
        waypoints: List<RouteWaypoint>? = null,
        trailMode: Boolean = false,
        northUpLocked: Boolean = false
    ): ByteArray? {
        return try {
            val z = zoom.coerceIn(14, 18)
            val bmp = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(if (darkMode) Color.parseColor("#05080D") else Color.parseColor("#E8ECEF"))

            val cx = WIDTH / 2f
            val cy = HEIGHT * 0.56f
            val (userWorldX, userWorldY) = latLonToWorldPx(userPos.latitude, userPos.longitude, z)

            val centerTileX = floor(userWorldX / TILE_SIZE).toInt()
            val centerTileY = floor(userWorldY / TILE_SIZE).toInt()

            canvas.save()
            if (!northUpLocked) {
                canvas.rotate(-headingDeg.toFloat(), cx, cy)
            }

            val tilePaint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                if (darkMode) colorFilter = createDarkMapColorFilter()
            }
            for (dx in -1..1) {
                for (dy in -1..1) {
                    val tx = centerTileX + dx
                    val ty = centerTileY + dy
                    val tile = fetchTileBitmap(z, tx, ty) ?: continue
                    val drawX = (tx * TILE_SIZE - userWorldX).toFloat() + cx
                    val drawY = (ty * TILE_SIZE - userWorldY).toFloat() + cy
                    canvas.drawBitmap(tile, drawX, drawY, tilePaint)
                }
            }

            if (!route.isNullOrEmpty() && route.size >= 2) {
                val path = Path()
                var started = false
                for (pt in route) {
                    val (wx, wy) = latLonToWorldPx(pt.latitude, pt.longitude, z)
                    val sx = (wx - userWorldX).toFloat() + cx
                    val sy = (wy - userWorldY).toFloat() + cy
                    if (abs(sx - cx) > 750f || abs(sy - cy) > 750f) {
                        if (started) {
                            path.lineTo(sx, sy)
                            started = false
                        }
                        continue
                    }
                    if (!started) {
                        path.moveTo(sx, sy)
                        started = true
                    } else {
                        path.lineTo(sx, sy)
                    }
                }

                val casingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = if (darkMode) Color.parseColor("#002B5C") else Color.parseColor("#0B2545")
                    strokeWidth = 13f
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                }
                val routePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = when {
                        trailMode && darkMode -> Color.parseColor("#2196F3")
                        darkMode -> Color.parseColor("#00E5FF")
                        else -> Color.parseColor("#1A73E8")
                    }
                    strokeWidth = 8.5f
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                }
                canvas.drawPath(path, casingPaint)
                canvas.drawPath(path, routePaint)
            }

            // Draw waypoint pins on the map (green pin with white ring)
            if (!waypoints.isNullOrEmpty()) {
                val wpRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = Color.WHITE
                }
                val wpFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = Color.parseColor("#00E676")
                }
                for (wp in waypoints) {
                    val (wx, wy) = latLonToWorldPx(wp.location.latitude, wp.location.longitude, z)
                    val sx = (wx - userWorldX).toFloat() + cx
                    val sy = (wy - userWorldY).toFloat() + cy
                    if (sx in -20f..(WIDTH + 20f) && sy in -20f..(HEIGHT + 20f)) {
                        canvas.drawCircle(sx, sy, 8f, wpRing)
                        canvas.drawCircle(sx, sy, 5.5f, wpFill)
                    }
                }
            }

            canvas.restore()

            val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = if (trailMode) Color.parseColor("#332196F3")
                else if (darkMode) Color.parseColor("#5500E5FF")
                else Color.parseColor("#441A73E8")
            }
            val markerFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = if (trailMode) Color.WHITE else Color.parseColor("#00E676")
            }
            val markerStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = if (trailMode) Color.parseColor("#0B0F14") else Color.WHITE
                strokeWidth = 3f
                strokeJoin = Paint.Join.ROUND
            }

            val arrow = Path().apply {
                moveTo(cx, cy - 17f)
                lineTo(cx + 12f, cy + 12f)
                lineTo(cx, cy + 5f)
                lineTo(cx - 12f, cy + 12f)
                close()
            }
            canvas.drawCircle(cx, cy, 20f, haloPaint)
            canvas.save()
            if (northUpLocked) {
                canvas.rotate(headingDeg.toFloat(), cx, cy)
            }
            canvas.drawPath(arrow, markerFill)
            canvas.drawPath(arrow, markerStroke)
            canvas.restore()

            val baos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 85, baos)
            bmp.recycle()
            baos.toByteArray()
        } catch (_: Exception) {
            null
        }
    }
}
