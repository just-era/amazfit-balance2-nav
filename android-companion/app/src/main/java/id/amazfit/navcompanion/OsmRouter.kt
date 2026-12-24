package id.amazfit.navcompanion

import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.util.GeoPoint
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.*

data class NavStep(
    val maneuverType: String,
    val modifier: String,
    val streetName: String,
    val location: GeoPoint,
    val distanceMeters: Double,
    val durationSeconds: Double
)

data class RouteResult(
    val geometry: List<GeoPoint>,
    val steps: List<NavStep>,
    val totalDistanceMeters: Double,
    val totalDurationSeconds: Double
)

object OsmRouter {

    fun searchPlace(query: String, biasLocation: GeoPoint? = null): Pair<GeoPoint, String>? {
        // 1. Try Photon (with location bias so nearby places in Indonesia rank first)
        try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val bias = if (biasLocation != null) {
                "&lat=${biasLocation.latitude}&lon=${biasLocation.longitude}"
            } else ""
            val url = URL("https://photon.komoot.io/api/?q=$encoded&limit=1$bias")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("User-Agent", "AmazfitNavCompanion/1.0 (Android)")
                setRequestProperty("Accept", "application/json")
                connectTimeout = 8000
                readTimeout = 8000
            }
            if (conn.responseCode in 200..299) {
                val text = conn.inputStream.bufferedReader().readText()
                val root = JSONObject(text)
                val features = root.getJSONArray("features")
                if (features.length() > 0) {
                    val first = features.getJSONObject(0)
                    val coords = first.getJSONObject("geometry").getJSONArray("coordinates")
                    val lon = coords.getDouble(0)
                    val lat = coords.getDouble(1)
                    val props = first.optJSONObject("properties")
                    val name = props?.optString("name")?.ifBlank { null }
                        ?: props?.optString("street")?.ifBlank { null }
                        ?: query
                    return GeoPoint(lat, lon) to name
                }
            }
        } catch (_: Exception) {
            // Fall through to Nominatim
        }

        // 2. Fallback to Nominatim (OpenStreetMap)
        val encoded = URLEncoder.encode(query, "UTF-8")
        val nomUrl = URL("https://nominatim.openstreetmap.org/search?format=json&limit=1&q=$encoded")
        val conn = (nomUrl.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("User-Agent", "AmazfitNavCompanion/1.0 (id.amazfit.navcompanion)")
            setRequestProperty("Accept", "application/json")
            connectTimeout = 10000
            readTimeout = 10000
        }
        val code = conn.responseCode
        if (code !in 200..299) {
            throw RuntimeException("Server pencarian HTTP $code")
        }
        val text = conn.inputStream.bufferedReader().readText()
        val arr = JSONArray(text)
        if (arr.length() == 0) return null
        val first = arr.getJSONObject(0)
        val lat = first.getString("lat").toDouble()
        val lon = first.getString("lon").toDouble()
        val displayName = first.optString("display_name", query).substringBefore(",")
        return GeoPoint(lat, lon) to displayName
    }

    fun fetchRoute(start: GeoPoint, end: GeoPoint): RouteResult? {
        val urlStr =
            "https://router.project-osrm.org/route/v1/driving/" +
                "${start.longitude},${start.latitude};${end.longitude},${end.latitude}" +
                "?steps=true&geometries=geojson&overview=full"
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("User-Agent", "AmazfitNavCompanion/1.0 (Android)")
            connectTimeout = 12000
            readTimeout = 12000
        }
        val code = conn.responseCode
        if (code !in 200..299) {
            throw RuntimeException("OSRM HTTP $code")
        }
        val text = conn.inputStream.bufferedReader().readText()
        val root = JSONObject(text)
        if (root.optString("code") != "Ok") return null

        val route = root.getJSONArray("routes").getJSONObject(0)
        val totalDist = route.getDouble("distance")
        val totalDur = route.getDouble("duration")

        val coordsJson = route.getJSONObject("geometry").getJSONArray("coordinates")
        val geometry = ArrayList<GeoPoint>(coordsJson.length())
        for (i in 0 until coordsJson.length()) {
            val pt = coordsJson.getJSONArray(i)
            geometry.add(GeoPoint(pt.getDouble(1), pt.getDouble(0)))
        }

        val steps = ArrayList<NavStep>()
        val legs = route.getJSONArray("legs")
        if (legs.length() > 0) {
            val stepsJson = legs.getJSONObject(0).getJSONArray("steps")
            for (i in 0 until stepsJson.length()) {
                val s = stepsJson.getJSONObject(i)
                val man = s.getJSONObject("maneuver")
                val loc = man.getJSONArray("location")
                steps.add(
                    NavStep(
                        maneuverType = man.optString("type", "turn"),
                        modifier = man.optString("modifier", "straight"),
                        streetName = s.optString("name", ""),
                        location = GeoPoint(loc.getDouble(1), loc.getDouble(0)),
                        distanceMeters = s.optDouble("distance", 0.0),
                        durationSeconds = s.optDouble("duration", 0.0)
                    )
                )
            }
        }
        return RouteResult(geometry, steps, totalDist, totalDur)
    }

    fun mapManeuver(type: String, modifier: String): String {
        if (type == "arrive") return "arrive"
        if (type == "roundabout" || type == "rotary") return "roundabout"
        return when (modifier) {
            "left" -> "turn-left"
            "right" -> "turn-right"
            "sharp left" -> "sharp-left"
            "sharp right" -> "sharp-right"
            "slight left" -> "slight-left"
            "slight right" -> "slight-right"
            "uturn" -> "uturn"
            else -> "straight"
        }
    }

    fun projectNearbyRoutePoints(
        userPos: GeoPoint,
        headingDeg: Double,
        route: List<GeoPoint>,
        metersRadius: Double = 250.0,
        canvasScalePxPerMeter: Double = 0.45
    ): JSONArray {
        val result = JSONArray()
        if (route.isEmpty()) return result

        var closestIdx = 0
        var minD = Double.MAX_VALUE
        for (i in route.indices) {
            val d = userPos.distanceToAsDouble(route[i])
            if (d < minD) {
                minD = d
                closestIdx = i
            }
        }

        val rad = Math.toRadians(-headingDeg)
        val cosH = cos(rad)
        val sinH = sin(rad)
        val metersPerDegLat = 111320.0
        val metersPerDegLon = 111320.0 * cos(Math.toRadians(userPos.latitude))

        var accumulated = 0.0
        var prev = route[closestIdx]
        for (i in closestIdx until route.size) {
            val pt = route[i]
            accumulated += prev.distanceToAsDouble(pt)
            prev = pt

            val eastMeters = (pt.longitude - userPos.longitude) * metersPerDegLon
            val northMeters = (pt.latitude - userPos.latitude) * metersPerDegLat

            val rx = eastMeters * cosH - northMeters * sinH
            val ry = eastMeters * sinH + northMeters * cosH

            val px = (rx * canvasScalePxPerMeter).roundToInt().coerceIn(-150, 150)
            val py = (-ry * canvasScalePxPerMeter).roundToInt().coerceIn(-130, 60)

            result.put(JSONArray().apply {
                put(px)
                put(py)
            })

            if (accumulated > metersRadius && result.length() >= 2) break
        }
        return result
    }
}
