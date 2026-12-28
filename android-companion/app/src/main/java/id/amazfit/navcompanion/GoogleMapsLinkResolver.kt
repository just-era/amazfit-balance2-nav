package id.amazfit.navcompanion

import org.osmdroid.util.GeoPoint
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.util.regex.Pattern

data class ResolvedMapsTarget(
    val location: GeoPoint? = null,
    val fallbackQuery: String? = null,
    val label: String = "Lokasi Google Maps"
)

/**
 * Resolves shared or pasted Google Maps links (maps.app.goo.gl, goo.gl/maps, google.com/maps,
 * geo:lat,lon, or raw "lat, lon") into a GeoPoint or searchable place query.
 */
object GoogleMapsLinkResolver {

    private val URL_REGEX = Pattern.compile("(https?://[^\\s\"'<>]+)", Pattern.CASE_INSENSITIVE)
    private val PIN_3D4D_REGEX = Pattern.compile("!3d(-?\\d+\\.\\d+)!4d(-?\\d+\\.\\d+)")
    private val AT_COORD_REGEX = Pattern.compile("@(-?\\d+\\.\\d+),(-?\\d+\\.\\d+)")
    private val QUERY_COORD_REGEX = Pattern.compile("[?&](?:q|ll|destination|daddr|center)=(-?\\d+\\.\\d+),(-?\\d+\\.\\d+)")
    private val GEO_URI_REGEX = Pattern.compile("geo:(-?\\d+\\.\\d+),(-?\\d+\\.\\d+)", Pattern.CASE_INSENSITIVE)
    private val RAW_COORD_REGEX = Pattern.compile("^\\s*(-?\\d{1,2}\\.\\d{3,})\\s*,\\s*(-?\\d{1,3}\\.\\d{3,})\\s*$")
    private val PLACE_PATH_REGEX = Pattern.compile("/maps/place/([^/?]+)")
    private val QUERY_TEXT_REGEX = Pattern.compile("[?&]q=([^&]+)")

    fun looksLikeMapsInput(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        val t = text.trim().lowercase()
        return t.contains("maps.app.goo.gl") ||
            t.contains("goo.gl/maps") ||
            t.contains("google.com/maps") ||
            t.contains("maps.google.") ||
            t.startsWith("geo:") ||
            RAW_COORD_REGEX.matcher(text).matches()
    }

    /**
     * Must be called on a background thread (follows HTTP redirects for short links).
     */
    fun resolve(rawInput: String): ResolvedMapsTarget? {
        val text = rawInput.trim()
        if (text.isEmpty()) return null

        // 1. Direct raw coordinates "lat, lon"
        val rawM = RAW_COORD_REGEX.matcher(text)
        if (rawM.matches()) {
            val pt = safePoint(rawM.group(1), rawM.group(2))
            if (pt != null) return ResolvedMapsTarget(location = pt, label = "Koordinat ${fmt(pt)}")
        }

        // 2. geo:lat,lon URI
        val geoM = GEO_URI_REGEX.matcher(text)
        if (geoM.find()) {
            val pt = safePoint(geoM.group(1), geoM.group(2))
            val qLabel = extractQueryLabel(text)
            if (pt != null) {
                return ResolvedMapsTarget(location = pt, label = qLabel ?: "Pin Lokasi (${fmt(pt)})")
            }
        }

        // 3. Extract URL from shared WhatsApp / browser text (strip trailing punctuation)
        val urlM = URL_REGEX.matcher(text)
        val initialUrl = if (urlM.find()) urlM.group(1)?.trimEnd('.', ',', ';', ':', '!', '?', ')') else null
        var finalUrl = if (initialUrl != null) followRedirects(initialUrl) else text
        if (finalUrl.contains("consent.google.", ignoreCase = true) && finalUrl.contains("continue=")) {
            val cont = finalUrl.substringAfter("continue=").substringBefore("&")
            try {
                finalUrl = URLDecoder.decode(cont, "UTF-8")
            } catch (_: Exception) {}
        }

        // Extract human-readable place label if present in /maps/place/<Name>/
        val placeLabel = extractPlaceName(finalUrl) ?: extractQueryLabel(finalUrl)

        // 4. Priority 1: Exact pin coordinates !3d<lat>!4d<lon>
        val pinM = PIN_3D4D_REGEX.matcher(finalUrl)
        var lastPin: GeoPoint? = null
        while (pinM.find()) {
            val pt = safePoint(pinM.group(1), pinM.group(2))
            if (pt != null) lastPin = pt
        }
        if (lastPin != null) {
            return ResolvedMapsTarget(location = lastPin, label = placeLabel ?: "Pin Google Maps")
        }

        // 5. Priority 2: Query parameter coordinates ?q=lat,lon / ?ll=lat,lon
        val qCoordM = QUERY_COORD_REGEX.matcher(finalUrl)
        if (qCoordM.find()) {
            val pt = safePoint(qCoordM.group(1), qCoordM.group(2))
            if (pt != null) {
                return ResolvedMapsTarget(location = pt, label = placeLabel ?: "Lokasi Google Maps")
            }
        }

        // 6. Priority 3: Viewport coordinates @lat,lon
        val atM = AT_COORD_REGEX.matcher(finalUrl)
        if (atM.find()) {
            val pt = safePoint(atM.group(1), atM.group(2))
            if (pt != null) {
                return ResolvedMapsTarget(location = pt, label = placeLabel ?: "Lokasi Google Maps")
            }
        }

        // 7. Fallback: place name query for Nominatim geocoding
        if (!placeLabel.isNullOrBlank()) {
            return ResolvedMapsTarget(fallbackQuery = placeLabel, label = placeLabel)
        }
        return null
    }

    private fun followRedirects(startUrl: String): String {
        var current = startUrl
        for (hop in 0 until 6) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(current).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 5000
                    readTimeout = 5000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
                }
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location") ?: break
                    current = if (loc.startsWith("http", ignoreCase = true)) loc else URL(URL(current), loc).toString()
                    // Stop early if redirect URL already has exact coordinates
                    if (PIN_3D4D_REGEX.matcher(current).find() || AT_COORD_REGEX.matcher(current).find()) {
                        return current
                    }
                } else {
                    break
                }
            } catch (_: Exception) {
                break
            } finally {
                try { conn?.disconnect() } catch (_: Exception) {}
            }
        }
        return current
    }

    private fun safePoint(latStr: String?, lonStr: String?): GeoPoint? {
        val lat = latStr?.toDoubleOrNull() ?: return null
        val lon = lonStr?.toDoubleOrNull() ?: return null
        if (lat < -90.0 || lat > 90.0 || lon < -180.0 || lon > 180.0) return null
        if (lat == 0.0 && lon == 0.0) return null
        return GeoPoint(lat, lon)
    }

    private fun extractPlaceName(url: String): String? {
        val m = PLACE_PATH_REGEX.matcher(url)
        if (!m.find()) return null
        val raw = m.group(1) ?: return null
        return try {
            URLDecoder.decode(raw.replace('+', ' '), "UTF-8").trim().takeIf { it.isNotBlank() && !it.startsWith("@") }
        } catch (_: Exception) {
            null
        }
    }

    private fun extractQueryLabel(url: String): String? {
        val m = QUERY_TEXT_REGEX.matcher(url)
        if (!m.find()) return null
        val raw = m.group(1) ?: return null
        return try {
            val decoded = URLDecoder.decode(raw.replace('+', ' '), "UTF-8").trim()
            if (RAW_COORD_REGEX.matcher(decoded).matches()) null else decoded.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    private fun fmt(pt: GeoPoint): String = String.format("%.5f, %.5f", pt.latitude, pt.longitude)
}
