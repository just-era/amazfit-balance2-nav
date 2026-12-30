package id.amazfit.navcompanion

import android.location.Location
import org.json.JSONObject
import org.osmdroid.util.GeoPoint
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

enum class PoiCategory(val label: String, val icon: String, val overpassFilter: String) {
    FUEL("SPBU / Bensin", "⛽", """nwr["amenity"="fuel"]"""),
    MOSQUE("Masjid / Musholla", "🕌", """nwr["amenity"="place_of_worship"]["religion"="muslim"]"""),
    CAFE("Rest Area / Kafe", "☕", """nwr["amenity"~"cafe|restaurant|fast_food"]"""),
    WORKSHOP("Bengkel Motor/Sepeda", "🔧", """nwr["shop"~"motorcycle|car_repair|bicycle"]"""),
    CLINIC("Klinik / RS / Apotek", "🏥", """nwr["amenity"~"hospital|clinic|pharmacy"]""")
}

data class NearbyPoi(
    val name: String,
    val category: PoiCategory,
    val location: GeoPoint,
    val distanceMeters: Double
)

data class RecordedTrackPoint(
    val lat: Double,
    val lon: Double,
    val eleM: Double,
    val timestampMs: Long,
    val speedKmh: Float = 0f
)

data class TripSummary(
    val pointCount: Int,
    val distanceMeters: Double,
    val durationSeconds: Long,
    val maxSpeedKmh: Int,
    val climbMeters: Int
)

/**
 * Provides 100% free outdoor/touring/cycling services without API keys:
 * - Open-Meteo destination weather & rain probability
 * - Overpass OpenStreetMap nearby POI search (SPBU, Masjid, Rest Area, Bengkel, Klinik)
 * - Thread-safe Trip Recorder with Strava-compatible GPX 1.1 export
 */
object TouringServicesManager {

    private const val USER_AGENT = "AmazfitNav/5.2.2 (+https://github.com/just-era/amazfit-balance2-nav)"

    fun fetchWeatherSummary(lat: Double, lon: Double): String? {
        var conn: HttpURLConnection? = null
        return try {
            val urlStr = String.format(
                Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,weather_code,wind_speed_10m&hourly=precipitation_probability&forecast_hours=3&timezone=auto",
                lat, lon
            )
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
                connectTimeout = 5000
                readTimeout = 5000
            }
            if (conn.responseCode !in 200..299) return null
            val root = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val cur = root.optJSONObject("current") ?: return null
            val temp = cur.optDouble("temperature_2m", Double.NaN)
            val code = cur.optInt("weather_code", 0)
            val wind = cur.optDouble("wind_speed_10m", 0.0).roundToInt()

            var rainPct = 0
            val hourly = root.optJSONObject("hourly")?.optJSONArray("precipitation_probability")
            if (hourly != null) {
                for (i in 0 until hourly.length()) {
                    val p = hourly.optInt(i, 0)
                    if (p > rainPct) rainPct = p
                }
            }

            if (temp.isNaN()) return null
            val (icon, desc) = weatherCodeInfo(code)
            String.format(Locale.US, "%s %.0f°C %s • Hujan %d%% • Angin %d km/j", icon, temp, desc, rainPct, wind)
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun weatherCodeInfo(code: Int): Pair<String, String> = when (code) {
        0 -> "☀️" to "Cerah"
        1, 2 -> "🌤️" to "Cerah Berawan"
        3 -> "☁️" to "Berawan"
        45, 48 -> "🌫️" to "Berkabut"
        51, 53, 55, 61, 63, 80, 81 -> "🌧️" to "Hujan"
        65, 82 -> "⛈️" to "Hujan Lebat"
        95, 96, 99 -> "⛈️" to "Badai Petir"
        else -> "⛅" to "Berawan"
    }

    fun searchNearbyPois(center: GeoPoint, category: PoiCategory, radiusM: Int = 3500): List<NearbyPoi> {
        val query = String.format(
            Locale.US,
            "[out:json][timeout:8];(%s(around:%d,%.5f,%.5f););out center 15;",
            category.overpassFilter, radiusM, center.latitude, center.longitude
        )
        val encoded = URLEncoder.encode(query, "UTF-8")
        val endpoints = listOf(
            "https://overpass-api.de/api/interpreter?data=$encoded",
            "https://overpass.kumi.systems/api/interpreter?data=$encoded"
        )
        for (urlStr in endpoints) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", USER_AGENT)
                    setRequestProperty("Accept", "application/json")
                    connectTimeout = 6000
                    readTimeout = 8000
                }
                if (conn.responseCode !in 200..299) continue
                val root = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                val elements = root.optJSONArray("elements") ?: continue
                val results = mutableListOf<NearbyPoi>()
                for (i in 0 until elements.length()) {
                    val el = elements.getJSONObject(i)
                    val centerObj = el.optJSONObject("center")
                    val lat = el.optDouble("lat", centerObj?.optDouble("lat", Double.NaN) ?: Double.NaN)
                    val lon = el.optDouble("lon", centerObj?.optDouble("lon", Double.NaN) ?: Double.NaN)
                    if (lat.isNaN() || lon.isNaN()) continue
                    val tags = el.optJSONObject("tags")
                    val name = tags?.optString("name")?.ifBlank { null }
                        ?: tags?.optString("brand")?.ifBlank { null }
                        ?: category.label
                    val pt = GeoPoint(lat, lon)
                    results.add(
                        NearbyPoi(
                            name = name,
                            category = category,
                            location = pt,
                            distanceMeters = center.distanceToAsDouble(pt)
                        )
                    )
                }
                return results.sortedBy { it.distanceMeters }.take(12)
            } catch (_: Exception) {
            } finally {
                conn?.disconnect()
            }
        }
        return emptyList()
    }
}

object TripRecorder {
    private val lock = Any()
    private val points = mutableListOf<RecordedTrackPoint>()
    @Volatile var isRecording: Boolean = false
        private set
    private var startTimeMs: Long = 0L
    private var lastTickMs: Long = 0L
    private var movingMs: Long = 0L
    private var totalDistM: Double = 0.0
    private var maxSpeedKmh: Int = 0
    private var totalClimbM: Double = 0.0
    private var totalDescentM: Double = 0.0
    private var maxEleM: Double = Double.NaN
    private var minEleM: Double = Double.NaN
    private var maxGradientPct: Double = 0.0
    private var lastRefEleM: Double = Double.NaN

    fun start() {
        synchronized(lock) {
            points.clear()
            totalDistM = 0.0
            maxSpeedKmh = 0
            totalClimbM = 0.0
            totalDescentM = 0.0
            maxEleM = Double.NaN
            minEleM = Double.NaN
            maxGradientPct = 0.0
            lastRefEleM = Double.NaN
            val now = System.currentTimeMillis()
            startTimeMs = now
            lastTickMs = now
            movingMs = 0L
            isRecording = true
        }
    }

    fun stop(): TripSummary {
        synchronized(lock) {
            isRecording = false
            return getSummaryLocked()
        }
    }

    fun onLocation(location: Location) {
        if (!isRecording) return
        val speedKmhF = if (location.hasSpeed()) (location.speed * 3.6f).coerceAtLeast(0f) else 0f
        val speedKmh = speedKmhF.roundToInt()
        val rawAlt = if (location.hasAltitude()) location.altitude else Double.NaN
        val ele = if (!rawAlt.isNaN() && rawAlt != 0.0) rawAlt else Double.NaN
        val now = System.currentTimeMillis()
        synchronized(lock) {
            if (!isRecording) return
            if (speedKmh > maxSpeedKmh) maxSpeedKmh = speedKmh
            val dtMs = (now - lastTickMs).coerceIn(0L, 15000L)
            lastTickMs = now
            if (speedKmhF >= 1.5f) {
                movingMs += dtMs
            }

            val prev = points.lastOrNull()
            var segDist = 0.0
            if (prev != null) {
                segDist = GeoPoint(prev.lat, prev.lon).distanceToAsDouble(GeoPoint(location.latitude, location.longitude))
                if (segDist < 8.0) return
                totalDistM += segDist
                if (speedKmhF < 1.5f) {
                    val segDt = (now - prev.timestampMs).coerceIn(1000L, 15000L)
                    movingMs += segDt
                }
            }
            if (!ele.isNaN()) {
                if (maxEleM.isNaN() || ele > maxEleM) maxEleM = ele
                if (minEleM.isNaN() || ele < minEleM) minEleM = ele
                if (lastRefEleM.isNaN()) {
                    lastRefEleM = ele
                } else {
                    val diff = ele - lastRefEleM
                    if (diff in 2.0..45.0) {
                        totalClimbM += diff
                        if (segDist >= 15.0) {
                            val grad = (diff / segDist) * 100.0
                            if (grad in 0.0..45.0 && grad > maxGradientPct) maxGradientPct = grad
                        }
                        lastRefEleM = ele
                    } else if (diff in -45.0..-2.0) {
                        totalDescentM += -diff
                        lastRefEleM = ele
                    } else if (kotlin.math.abs(diff) > 45.0) {
                        // Reset baseline on large GPS altitude jump without inflating climb
                        lastRefEleM = ele
                    }
                }
            }
            val effectiveSpeed = if (speedKmhF > 0.2f) {
                speedKmhF
            } else if (prev != null && segDist > 0.0) {
                val segSec = ((now - prev.timestampMs) / 1000.0).coerceAtLeast(1.0)
                ((segDist / segSec) * 3.6).toFloat().coerceIn(0f, 180f)
            } else {
                0f
            }
            points.add(
                RecordedTrackPoint(
                    lat = location.latitude,
                    lon = location.longitude,
                    eleM = ele,
                    timestampMs = now,
                    speedKmh = effectiveSpeed
                )
            )
        }
    }

    fun getSummary(): TripSummary {
        synchronized(lock) {
            return getSummaryLocked()
        }
    }

    fun buildTripRecord(title: String, modeLabel: String): TripRecord? {
        synchronized(lock) {
            if (points.size < 2) return null
            val endMs = System.currentTimeMillis()
            val startMs = if (startTimeMs > 0L) startTimeMs else points.first().timestampMs
            val durSec = ((endMs - startMs) / 1000L).coerceAtLeast(1L)
            val movSec = (movingMs / 1000L).coerceIn(1L, durSec)
            val avgKmh = if (movSec > 0L) (totalDistM / 1000.0) / (movSec / 3600.0) else 0.0
            val snapshot = TripHistoryManager.downsamplePoints(points.toList(), maxPoints = 360)
            return TripRecord(
                id = "trip_${startMs}",
                title = title.ifBlank { "Perjalanan Amazfit Nav" },
                modeLabel = modeLabel.ifBlank { "Navigasi" },
                startTimeMs = startMs,
                endTimeMs = endMs,
                distanceMeters = totalDistM,
                durationSeconds = durSec,
                movingSeconds = movSec,
                avgSpeedKmh = avgKmh.coerceIn(0.0, 220.0),
                maxSpeedKmh = maxSpeedKmh.coerceAtLeast(avgKmh.roundToInt()),
                climbMeters = totalClimbM.roundToInt(),
                descentMeters = totalDescentM.roundToInt(),
                maxElevationM = if (maxEleM.isNaN()) 0.0 else maxEleM,
                minElevationM = if (minEleM.isNaN()) 0.0 else minEleM,
                maxGradientPct = maxGradientPct.roundToInt().coerceIn(0, 45),
                points = snapshot
            )
        }
    }

    private fun getSummaryLocked(): TripSummary {
        val durSec = if (startTimeMs > 0L) ((System.currentTimeMillis() - startTimeMs) / 1000L).coerceAtLeast(0L) else 0L
        return TripSummary(
            pointCount = points.size,
            distanceMeters = totalDistM,
            durationSeconds = durSec,
            maxSpeedKmh = maxSpeedKmh,
            climbMeters = totalClimbM.roundToInt()
        )
    }

    fun exportRecordedGpx(title: String): String? {
        val snapshot = synchronized(lock) { points.toList() }
        return exportPointsToGpx(snapshot, title)
    }

    fun exportPointsToGpx(snapshot: List<RecordedTrackPoint>, title: String): String? {
        if (snapshot.size < 2) return null

        val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val safeTitle = title.ifBlank { "Rekaman Perjalanan" }
            .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        val sb = StringBuilder(snapshot.size * 96 + 512)
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<gpx version=\"1.1\" creator=\"Amazfit Watch Nav v5.2\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        sb.append("  <metadata><name>").append(safeTitle).append("</name></metadata>\n")
        sb.append("  <trk>\n    <name>").append(safeTitle).append("</name>\n    <trkseg>\n")
        for (p in snapshot) {
            sb.append(String.format(Locale.US, "      <trkpt lat=\"%.6f\" lon=\"%.6f\">", p.lat, p.lon))
            if (!p.eleM.isNaN()) {
                sb.append(String.format(Locale.US, "<ele>%.1f</ele>", p.eleM))
            }
            sb.append("<time>").append(isoFmt.format(Date(p.timestampMs))).append("</time>")
            sb.append("</trkpt>\n")
        }
        sb.append("    </trkseg>\n  </trk>\n</gpx>\n")
        return sb.toString()
    }
}
