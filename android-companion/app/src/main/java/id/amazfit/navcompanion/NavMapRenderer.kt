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

    // 360x360 scaled cleanly to 480x480 full-screen on Amazfit Balance 2 (fast BLE + crisp labels)
    private const val WIDTH = 360
    private const val HEIGHT = 360
    private const val TILE_SIZE = 256
    private const val ZOOM = 16

    // Cache up to 48 OSM tiles in RAM so moving along a route barely hits the network
    private val tileCache = object : LruCache<String, Bitmap>(48) {}

    private fun latLonToWorldPx(lat: Double, lon: Double, zoom: Int): Pair<Double, Double> {
        val n = (1 shl zoom).toDouble()
        val x = (lon + 180.0) / 360.0 * n * TILE_SIZE
        val latRad = Math.toRadians(lat.coerceIn(-85.0511, 85.0511))
        val y = (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n * TILE_SIZE
        return x to y
    }

    private fun fetchTile(z: Int, x: Int, y: Int): Bitmap? {
        val maxTile = 1 shl z
        if (y < 0 || y >= maxTile) return null
        val wrappedX = ((x % maxTile) + maxTile) % maxTile
        val key = "$z/$wrappedX/$y"

        synchronized(tileCache) {
            tileCache.get(key)?.let { return it }
        }

        var conn: HttpURLConnection? = null
        return try {
            val url = URL("https://tile.openstreetmap.org/$z/$wrappedX/$y.png")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("User-Agent", "AmazfitNavCompanion/1.0 (id.amazfit.navcompanion)")
                connectTimeout = 5000
                readTimeout = 5000
            }
            if (conn.responseCode in 200..299) {
                val bmp = conn.inputStream.use { BitmapFactory.decodeStream(it) }
                if (bmp != null) {
                    synchronized(tileCache) {
                        tileCache.put(key, bmp)
                    }
                }
                bmp
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    fun renderMapPng(
        userPos: GeoPoint,
        headingDeg: Double,
        route: List<GeoPoint>?
    ): ByteArray? {
        return try {
            val bmp = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.parseColor("#131B24"))

            // Place user marker slightly below center so more road ahead is visible between HUD pills
            val cx = WIDTH / 2f
            val cy = HEIGHT * 0.60f
            val (userWorldX, userWorldY) = latLonToWorldPx(userPos.latitude, userPos.longitude, ZOOM)

            val centerTileX = floor(userWorldX / TILE_SIZE).toInt()
            val centerTileY = floor(userWorldY / TILE_SIZE).toInt()

            canvas.save()
            // Rotate counter-clockwise by heading so forward travel direction points UP
            canvas.rotate(-headingDeg.toFloat(), cx, cy)

            val tilePaint = Paint(Paint.FILTER_BITMAP_FLAG)
            for (dx in -1..1) {
                for (dy in -1..1) {
                    val tx = centerTileX + dx
                    val ty = centerTileY + dy
                    val tile = fetchTile(ZOOM, tx, ty) ?: continue
                    val drawX = (tx * TILE_SIZE - userWorldX).toFloat() + cx
                    val drawY = (ty * TILE_SIZE - userWorldY).toFloat() + cy
                    canvas.drawBitmap(tile, drawX, drawY, tilePaint)
                }
            }

            // Draw active route polyline aligned to OSM roads
            if (!route.isNullOrEmpty() && route.size >= 2) {
                val path = Path()
                var started = false
                for (pt in route) {
                    val (wx, wy) = latLonToWorldPx(pt.latitude, pt.longitude, ZOOM)
                    val sx = (wx - userWorldX).toFloat() + cx
                    val sy = (wy - userWorldY).toFloat() + cy
                    if (abs(sx - cx) > 700f || abs(sy - cy) > 700f) {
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
                    color = Color.parseColor("#0B0F14")
                    strokeWidth = 12f
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                }
                val routePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = Color.parseColor("#00A8FF")
                    strokeWidth = 8f
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                }
                canvas.drawPath(path, casingPaint)
                canvas.drawPath(path, routePaint)
            }

            canvas.restore()

            // Draw user position navigation arrow pointing UP
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = Color.parseColor("#99000000")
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
            canvas.drawCircle(cx, cy, 17f, shadowPaint)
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
