package id.amazfit.navcompanion

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.LruCache
import org.osmdroid.util.GeoPoint
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.*

object NavMapRenderer {

    private const val WIDTH = 360
    private const val HEIGHT = 360
    private const val TILE_SIZE = 256

    // Separate cache key per theme (dark/light) & zoom
    private val tileCache = object : LruCache<String, Bitmap>(64) {}

    private fun latLonToWorldPx(lat: Double, lon: Double, zoom: Int): Pair<Double, Double> {
        val n = (1 shl zoom).toDouble()
        val x = (lon + 180.0) / 360.0 * n * TILE_SIZE
        val latRad = Math.toRadians(lat.coerceIn(-85.0511, 85.0511))
        val y = (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n * TILE_SIZE
        return x to y
    }

    private fun fetchTile(z: Int, x: Int, y: Int, darkMode: Boolean): Bitmap? {
        val maxTile = 1 shl z
        if (y < 0 || y >= maxTile) return null
        val wrappedX = ((x % maxTile) + maxTile) % maxTile
        val style = if (darkMode) "dark" else "voyager"
        val key = "$style/$z/$wrappedX/$y"

        synchronized(tileCache) {
            tileCache.get(key)?.let { return it }
        }

        // CartoDB Dark Matter (crisp AMOLED night mode) & CartoDB Voyager (clean Google Maps-like day mode)
        val urls = if (darkMode) {
            listOf(
                "https://a.basemaps.cartocdn.com/dark_all/$z/$wrappedX/$y.png",
                "https://tile.openstreetmap.org/$z/$wrappedX/$y.png"
            )
        } else {
            listOf(
                "https://a.basemaps.cartocdn.com/rastertiles/voyager/$z/$wrappedX/$y.png",
                "https://tile.openstreetmap.org/$z/$wrappedX/$y.png"
            )
        }

        for (u in urls) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(u).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "AmazfitNavCompanion/2.0 (id.amazfit.navcompanion)")
                    connectTimeout = 5000
                    readTimeout = 5000
                }
                if (conn.responseCode in 200..299) {
                    val bmp = conn.inputStream.use { BitmapFactory.decodeStream(it) }
                    if (bmp != null) {
                        synchronized(tileCache) { tileCache.put(key, bmp) }
                        return bmp
                    }
                }
            } catch (_: Exception) {
            } finally {
                conn?.disconnect()
            }
        }
        return null
    }

    fun renderMapPng(
        userPos: GeoPoint,
        headingDeg: Double,
        route: List<GeoPoint>?,
        zoom: Int = 16,
        darkMode: Boolean = true
    ): ByteArray? {
        return try {
            val z = zoom.coerceIn(14, 18)
            val bmp = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(if (darkMode) Color.parseColor("#0D1520") else Color.parseColor("#E8ECEF"))

            // Place user marker slightly below center so more road ahead is visible between HUD bars
            val cx = WIDTH / 2f
            val cy = HEIGHT * 0.58f
            val (userWorldX, userWorldY) = latLonToWorldPx(userPos.latitude, userPos.longitude, z)

            val centerTileX = floor(userWorldX / TILE_SIZE).toInt()
            val centerTileY = floor(userWorldY / TILE_SIZE).toInt()

            canvas.save()
            canvas.rotate(-headingDeg.toFloat(), cx, cy)

            val tilePaint = Paint(Paint.FILTER_BITMAP_FLAG)
            for (dx in -1..1) {
                for (dy in -1..1) {
                    val tx = centerTileX + dx
                    val ty = centerTileY + dy
                    val tile = fetchTile(z, tx, ty, darkMode) ?: continue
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
                    color = if (darkMode) Color.parseColor("#004D7A") else Color.parseColor("#0B2545")
                    strokeWidth = 13f
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                }
                val routePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = if (darkMode) Color.parseColor("#00E5FF") else Color.parseColor("#1A73E8")
                    strokeWidth = 8f
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                }
                canvas.drawPath(path, casingPaint)
                canvas.drawPath(path, routePaint)
            }

            canvas.restore()

            // Crisp Google Maps-style navigation chevron
            val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = if (darkMode) Color.parseColor("#5500E5FF") else Color.parseColor("#441A73E8")
            }
            val markerFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = Color.parseColor("#00E676")
            }
            val markerStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = Color.WHITE
                strokeWidth = 3f
                strokeJoin = Paint.Join.ROUND
            }

            val arrow = Path().apply {
                moveTo(cx, cy - 16f)
                lineTo(cx + 12f, cy + 12f)
                lineTo(cx, cy + 6f)
                lineTo(cx - 12f, cy + 12f)
                close()
            }
            canvas.drawCircle(cx, cy, 20f, haloPaint)
            canvas.drawPath(arrow, markerFill)
            canvas.drawPath(arrow, markerStroke)

            val baos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 85, baos)
            bmp.recycle()
            baos.toByteArray()
        } catch (_: Exception) {
            null
        }
    }
}
