package id.amazfit.navcompanion

import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.util.GeoPoint
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.*

enum class VehicleMode(
    val id: String,
    val label: String,
    val shortLabel: String,
    val valhallaCosting: String,
    val osrmProfile: String
) {
    CAR("car", "Mobil", "Mobil", "auto", "driving"),
    MOTORCYCLE("motorcycle", "Motor", "Motor", "motor_scooter", "driving"),
    BIKE("bike", "Bersepeda", "Sepeda", "bicycle", "bike"),
    WALK("walk", "Jalan Kaki", "Jalan", "pedestrian", "foot"),
    HIKE("hike", "Hiking / Trail", "Hiking", "pedestrian", "foot"),
    BUS("bus", "Bus", "Bus", "bus", "driving")
}

data class PlaceSuggestion(
    val name: String,
    val subtitle: String,
    val location: GeoPoint,
    val distanceMeters: Double?
)

data class NavStep(
    val maneuver: String,
    val streetName: String,
    val instruction: String,
    val location: GeoPoint,
    val shapeIndex: Int,
    val distanceMeters: Double,
    val durationSeconds: Double
)

data class RouteResult(
    val mode: VehicleMode,
    val geometry: List<GeoPoint>,
    val cumulativeMeters: DoubleArray,
    val steps: List<NavStep>,
    val totalDistanceMeters: Double,
    val totalDurationSeconds: Double,
    val summaryLabel: String,
    val engineUsed: String,
    val elevations: DoubleArray = DoubleArray(0),
    val waypoints: List<RouteWaypoint> = emptyList(),
    val isHeadingBack: Boolean = false
)

object OsmRouter {

    private const val USER_AGENT = "AmazfitNav/3.1 (+https://github.com/just-era/amazfit-balance2-nav)"

    /**
     * Google Maps-style live autocomplete suggestions via Photon (location-biased) + Nominatim fallback.
     */
    fun searchSuggestions(query: String, biasLocation: GeoPoint? = null, limit: Int = 6): List<PlaceSuggestion> {
        val results = mutableListOf<PlaceSuggestion>()
        val encoded = URLEncoder.encode(query, "UTF-8")

        // 1. Photon autocomplete (fast, great partial matching)
        var photonConn: HttpURLConnection? = null
        try {
            val bias = if (biasLocation != null) {
                "&lat=${biasLocation.latitude}&lon=${biasLocation.longitude}"
            } else ""
            val url = URL("https://photon.komoot.io/api/?q=$encoded&limit=$limit$bias")
            photonConn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
                connectTimeout = 6000
                readTimeout = 6000
            }
            if (photonConn.responseCode in 200..299) {
                val text = photonConn.inputStream.bufferedReader().use { it.readText() }
                val features = JSONObject(text).optJSONArray("features")
                if (features != null) {
                    for (i in 0 until features.length()) {
                        val f = features.getJSONObject(i)
                        val coords = f.getJSONObject("geometry").getJSONArray("coordinates")
                        val pt = GeoPoint(coords.getDouble(1), coords.getDouble(0))
                        val props = f.optJSONObject("properties")
                        val name = props?.optString("name")?.ifBlank { null }
                            ?: props?.optString("street")?.ifBlank { null }
                            ?: query
                        val subParts = listOfNotNull(
                            props?.optString("street")?.ifBlank { null }?.takeIf { it != name },
                            props?.optString("district")?.ifBlank { null },
                            props?.optString("city")?.ifBlank { null },
                            props?.optString("county")?.ifBlank { null },
                            props?.optString("state")?.ifBlank { null },
                            props?.optString("country")?.ifBlank { null }
                        ).distinct()
                        val dist = biasLocation?.distanceToAsDouble(pt)
                        results.add(
                            PlaceSuggestion(
                                name = name,
                                subtitle = subParts.joinToString(", ").ifBlank {
                                    "%.5f, %.5f".format(pt.latitude, pt.longitude)
                                },
                                location = pt,
                                distanceMeters = dist
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            photonConn?.disconnect()
        }

        if (results.isNotEmpty()) return results

        // 2. Fallback to Nominatim (Indonesia first, then global if empty)
        for (urlStr in listOf(
            "https://nominatim.openstreetmap.org/search?format=json&limit=$limit&countrycodes=id&q=$encoded",
            "https://nominatim.openstreetmap.org/search?format=json&limit=$limit&q=$encoded"
        )) {
            var nomConn: HttpURLConnection? = null
            try {
                nomConn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", USER_AGENT)
                    setRequestProperty("Accept", "application/json")
                    connectTimeout = 8000
                    readTimeout = 8000
                }
                if (nomConn.responseCode in 200..299) {
                    val arr = JSONArray(nomConn.inputStream.bufferedReader().use { it.readText() })
                    for (i in 0 until arr.length()) {
                        val item = arr.getJSONObject(i)
                        val pt = GeoPoint(item.getString("lat").toDouble(), item.getString("lon").toDouble())
                        val full = item.optString("display_name", query)
                        val name = full.substringBefore(",").trim()
                        val sub = full.substringAfter(",", "").trim()
                        results.add(
                            PlaceSuggestion(
                                name = name,
                                subtitle = sub,
                                location = pt,
                                distanceMeters = biasLocation?.distanceToAsDouble(pt)
                            )
                        )
                    }
                }
            } catch (_: Exception) {
            } finally {
                nomConn?.disconnect()
            }
            if (results.isNotEmpty()) break
        }
        return results
    }

    /**
     * Fetches routes tailored to the selected VehicleMode (Car, Motorcycle avoid-tolls, Walk, Bus).
     * Uses public Valhalla (FOSSGIS) first with Indonesian turn instructions & alternate routes,
     * falling back automatically to OSRM if needed.
     */
    fun fetchRoutes(
        start: GeoPoint,
        end: GeoPoint,
        mode: VehicleMode,
        avoidTolls: Boolean,
        viaPoints: List<GeoPoint> = emptyList()
    ): List<RouteResult> {
        val valhallaRoutes = tryFetchValhalla(start, end, mode, avoidTolls, viaPoints)
        if (valhallaRoutes.isNotEmpty()) return valhallaRoutes

        val osrm = tryFetchOsrm(start, end, mode, viaPoints)
        return if (osrm != null) listOf(osrm) else emptyList()
    }

    private fun tryFetchValhalla(
        start: GeoPoint,
        end: GeoPoint,
        mode: VehicleMode,
        avoidTolls: Boolean,
        viaPoints: List<GeoPoint> = emptyList()
    ): List<RouteResult> {
        var conn: HttpURLConnection? = null
        return try {
            val costingOptions = JSONObject()
            when (mode) {
                VehicleMode.CAR -> {
                    val opts = JSONObject()
                    if (avoidTolls) {
                        opts.put("use_tolls", 0.0)
                        opts.put("toll_booth_penalty", 3600.0)
                        opts.put("use_highways", 0.35)
                    } else {
                        opts.put("use_tolls", 0.85)
                        opts.put("use_highways", 1.0)
                    }
                    costingOptions.put("auto", opts)
                }
                VehicleMode.MOTORCYCLE -> {
                    // Motor in Indonesia MUST avoid toll roads & expressways
                    costingOptions.put(
                        "motor_scooter",
                        JSONObject().apply {
                            put("use_tolls", 0.0)
                            put("use_highways", 0.0)
                            put("use_primary", 0.7)
                            put("top_speed", 70)
                        }
                    )
                }
                VehicleMode.BIKE -> {
                    costingOptions.put(
                        "bicycle",
                        JSONObject().apply {
                            put("bicycle_type", "Hybrid")
                            put("cycling_speed", 20.0)
                            put("use_roads", 0.45)
                            put("use_hills", 0.5)
                            put("avoid_bad_surfaces", 0.4)
                        }
                    )
                }
                VehicleMode.WALK -> {
                    costingOptions.put(
                        "pedestrian",
                        JSONObject().apply {
                            put("walking_speed", 5.1)
                            put("use_ferry", 0.0)
                        }
                    )
                }
                VehicleMode.HIKE -> {
                    costingOptions.put(
                        "pedestrian",
                        JSONObject().apply {
                            put("walking_speed", 3.6)
                            put("use_tracks", 1.0)
                            put("use_hills", 0.85)
                            put("use_ferry", 0.0)
                        }
                    )
                }
                VehicleMode.BUS -> {
                    costingOptions.put(
                        "bus",
                        JSONObject().apply {
                            put("use_tolls", if (avoidTolls) 0.0 else 0.3)
                            put("use_highways", 0.6)
                        }
                    )
                }
            }

            val allPts = mutableListOf(start)
            allPts.addAll(viaPoints)
            allPts.add(end)

            val locationsArr = JSONArray()
            for (i in allPts.indices) {
                val p = allPts[i]
                locationsArr.put(JSONObject().apply {
                    put("lat", p.latitude)
                    put("lon", p.longitude)
                    if (i > 0 && i < allPts.lastIndex) {
                        put("type", "break")
                    }
                })
            }

            val reqBody = JSONObject().apply {
                put("locations", locationsArr)
                put("costing", mode.valhallaCosting)
                put("costing_options", costingOptions)
                put("alternates", if (viaPoints.isEmpty()) 1 else 0)
                put(
                    "directions_options",
                    JSONObject().apply {
                        put("units", "kilometers")
                        put("language", "id-ID")
                    }
                )
            }

            val url = URL("https://valhalla1.openstreetmap.de/route")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("User-Agent", "AmazfitNavCompanion/2.0 (Android)")
                connectTimeout = 10000
                readTimeout = 12000
            }
            conn.outputStream.use { it.write(reqBody.toString().toByteArray(Charsets.UTF_8)) }

            if (conn.responseCode !in 200..299) return emptyList()
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            val root = JSONObject(text)

            val out = mutableListOf<RouteResult>()
            root.optJSONObject("trip")?.let { trip ->
                parseValhallaTrip(trip, mode, if (avoidTolls || mode == VehicleMode.MOTORCYCLE) "Tanpa Tol" else "Rute Utama")?.let {
                    out.add(it)
                }
            }
            val alts = root.optJSONArray("alternates")
            if (alts != null) {
                for (i in 0 until alts.length()) {
                    val altTrip = alts.getJSONObject(i).optJSONObject("trip") ?: continue
                    parseValhallaTrip(altTrip, mode, "Alternatif ${i + 1}")?.let { out.add(it) }
                }
            }
            out
        } catch (_: Exception) {
            emptyList()
        } finally {
            conn?.disconnect()
        }
    }

    private fun parseValhallaTrip(trip: JSONObject, mode: VehicleMode, label: String): RouteResult? {
        val legs = trip.optJSONArray("legs") ?: return null
        if (legs.length() == 0) return null

        val geometry = ArrayList<GeoPoint>()
        val steps = ArrayList<NavStep>()

        for (legIdx in 0 until legs.length()) {
            val leg = legs.getJSONObject(legIdx)
            val shapeStr = leg.optString("shape", "")
            if (shapeStr.isBlank()) continue
            val legGeom = decodePolyline6(shapeStr)
            if (legGeom.size < 2) continue

            val offset = if (geometry.isEmpty()) 0 else geometry.size - 1
            if (geometry.isEmpty()) {
                geometry.addAll(legGeom)
            } else {
                geometry.addAll(legGeom.drop(1))
            }

            val maneuvers = leg.optJSONArray("maneuvers")
            if (maneuvers != null) {
                for (i in 0 until maneuvers.length()) {
                    val m = maneuvers.getJSONObject(i)
                    val typeCode = m.optInt("type", 8)
                    val localIdx = m.optInt("begin_shape_index", 0).coerceIn(0, legGeom.lastIndex)
                    val globalIdx = (offset + localIdx).coerceIn(0, geometry.lastIndex)
                    val streetArr = m.optJSONArray("street_names")
                    val street = if (streetArr != null && streetArr.length() > 0) {
                        streetArr.optString(0, "")
                    } else ""
                    val mappedMan = mapValhallaManeuver(typeCode)
                    // Avoid duplicate intermediate "arrive" steps except at the final leg
                    if (mappedMan == "arrive" && legIdx < legs.length() - 1) continue
                    val instruction = m.optString("instruction", "").ifBlank {
                        buildIndonesianInstruction(mappedMan, street)
                    }
                    steps.add(
                        NavStep(
                            maneuver = mappedMan,
                            streetName = street,
                            instruction = instruction,
                            location = geometry[globalIdx],
                            shapeIndex = globalIdx,
                            distanceMeters = m.optDouble("length", 0.0) * 1000.0,
                            durationSeconds = m.optDouble("time", 0.0)
                        )
                    )
                }
            }
        }
        if (geometry.size < 2) return null
        val cumulative = buildCumulativeMeters(geometry)

        val summary = trip.optJSONObject("summary")
        val totalDist = (summary?.optDouble("length", 0.0) ?: 0.0) * 1000.0
        val totalDur = summary?.optDouble("time", 0.0) ?: 0.0

        return RouteResult(
            mode = mode,
            geometry = geometry,
            cumulativeMeters = cumulative,
            steps = steps,
            totalDistanceMeters = if (totalDist > 0) totalDist else cumulative.last(),
            totalDurationSeconds = totalDur,
            summaryLabel = label,
            engineUsed = "Valhalla"
        )
    }

    private fun tryFetchOsrm(
        start: GeoPoint,
        end: GeoPoint,
        mode: VehicleMode,
        viaPoints: List<GeoPoint> = emptyList()
    ): RouteResult? {
        var conn: HttpURLConnection? = null
        return try {
            val allPts = mutableListOf(start)
            allPts.addAll(viaPoints)
            allPts.add(end)
            val coordsPath = allPts.joinToString(";") { "${it.longitude},${it.latitude}" }
            val urlStr =
                "https://router.project-osrm.org/route/v1/${mode.osrmProfile}/$coordsPath" +
                    "?steps=true&geometries=geojson&overview=full"
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("User-Agent", USER_AGENT)
                connectTimeout = 10000
                readTimeout = 10000
            }
            if (conn.responseCode !in 200..299) return null
            val root = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            if (root.optString("code") != "Ok") return null

            val route = root.getJSONArray("routes").getJSONObject(0)
            val coordsJson = route.getJSONObject("geometry").getJSONArray("coordinates")
            val geometry = ArrayList<GeoPoint>(coordsJson.length())
            for (i in 0 until coordsJson.length()) {
                val pt = coordsJson.getJSONArray(i)
                geometry.add(GeoPoint(pt.getDouble(1), pt.getDouble(0)))
            }
            if (geometry.size < 2) return null
            val cumulative = buildCumulativeMeters(geometry)

            val steps = ArrayList<NavStep>()
            val legs = route.getJSONArray("legs")
            for (legIdx in 0 until legs.length()) {
                val stepsJson = legs.getJSONObject(legIdx).getJSONArray("steps")
                for (i in 0 until stepsJson.length()) {
                    val s = stepsJson.getJSONObject(i)
                    val man = s.getJSONObject("maneuver")
                    val loc = man.getJSONArray("location")
                    val pt = GeoPoint(loc.getDouble(1), loc.getDouble(0))
                    val maneuver = mapOsrmManeuver(man.optString("type", "turn"), man.optString("modifier", "straight"))
                    if (maneuver == "arrive" && legIdx < legs.length() - 1) continue
                    val street = s.optString("name", "")
                    val (idx, _) = findClosestPoint(pt, geometry)
                    steps.add(
                        NavStep(
                            maneuver = maneuver,
                            streetName = street,
                            instruction = buildIndonesianInstruction(maneuver, street),
                            location = pt,
                            shapeIndex = idx,
                            distanceMeters = s.optDouble("distance", 0.0),
                            durationSeconds = s.optDouble("duration", 0.0)
                        )
                    )
                }
            }
            RouteResult(
                mode = mode,
                geometry = geometry,
                cumulativeMeters = cumulative,
                steps = steps,
                totalDistanceMeters = route.getDouble("distance"),
                totalDurationSeconds = route.getDouble("duration"),
                summaryLabel = "Rute OSRM",
                engineUsed = "OSRM"
            )
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun decodePolyline6(encoded: String): List<GeoPoint> {
        val poly = ArrayList<GeoPoint>()
        var index = 0
        val len = encoded.length
        var lat = 0
        var lng = 0
        while (index < len) {
            var b: Int
            var shift = 0
            var result = 0
            do {
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20 && index < len)
            val dLat = if ((result and 1) != 0) (result shr 1).inv() else (result shr 1)
            lat += dLat

            shift = 0
            result = 0
            do {
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20 && index < len)
            val dLng = if ((result and 1) != 0) (result shr 1).inv() else (result shr 1)
            lng += dLng

            poly.add(GeoPoint(lat / 1e6, lng / 1e6))
        }
        return poly
    }

    private fun buildCumulativeMeters(geometry: List<GeoPoint>): DoubleArray {
        val arr = DoubleArray(geometry.size)
        var acc = 0.0
        for (i in 1 until geometry.size) {
            acc += geometry[i - 1].distanceToAsDouble(geometry[i])
            arr[i] = acc
        }
        return arr
    }

    private fun mapValhallaManeuver(type: Int): String = when (type) {
        4, 5, 6 -> "arrive"
        9, 18, 20, 23 -> "slight-right"
        10 -> "turn-right"
        11 -> "sharp-right"
        12, 13 -> "uturn"
        14 -> "sharp-left"
        15 -> "turn-left"
        16, 19, 21, 24 -> "slight-left"
        26, 27 -> "roundabout"
        else -> "straight"
    }

    private fun mapOsrmManeuver(type: String, modifier: String): String {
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

    fun buildIndonesianInstruction(maneuver: String, street: String): String {
        val action = when (maneuver) {
            "turn-left" -> "Belok kiri"
            "turn-right" -> "Belok kanan"
            "sharp-left" -> "Belok tajam ke kiri"
            "sharp-right" -> "Belok tajam ke kanan"
            "slight-left" -> "Ambil serong kiri"
            "slight-right" -> "Ambil serong kanan"
            "uturn" -> "Putar balik"
            "roundabout" -> "Masuk bundaran"
            "arrive" -> "Anda telah tiba di tujuan"
            else -> "Lurus terus"
        }
        return if (street.isNotBlank() && maneuver != "arrive") "$action ke $street" else action
    }

    fun bearingDegrees(from: GeoPoint, to: GeoPoint): Double {
        val lat1 = Math.toRadians(from.latitude)
        val lat2 = Math.toRadians(to.latitude)
        val dLon = Math.toRadians(to.longitude - from.longitude)
        val y = sin(dLon) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
    }

    fun findClosestPoint(userPos: GeoPoint, route: List<GeoPoint>): Pair<Int, Double> {
        var closestIdx = 0
        var minD = Double.MAX_VALUE
        for (i in route.indices) {
            val d = userPos.distanceToAsDouble(route[i])
            if (d < minD) {
                minD = d
                closestIdx = i
            }
        }
        return closestIdx to minD
    }

    fun projectNearbyRoutePoints(
        userPos: GeoPoint,
        headingDeg: Double,
        route: List<GeoPoint>,
        metersRadius: Double = 250.0,
        canvasScalePxPerMeter: Double = 0.45,
        maxPoints: Int = 18
    ): JSONArray {
        val result = JSONArray()
        if (route.isEmpty()) return result

        val (closestIdx, _) = findClosestPoint(userPos, route)
        val rad = Math.toRadians(headingDeg)
        val cosH = cos(rad)
        val sinH = sin(rad)
        val metersPerDegLat = 111320.0
        val metersPerDegLon = 111320.0 * cos(Math.toRadians(userPos.latitude))

        var accumulated = 0.0
        var prev = route[closestIdx]
        var lastPx = Int.MIN_VALUE
        var lastPy = Int.MIN_VALUE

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

            val isFirstOrLast = (i == closestIdx || i == route.lastIndex)
            val movedEnough = lastPx == Int.MIN_VALUE || (abs(px - lastPx) + abs(py - lastPy) >= 6)

            if (isFirstOrLast || movedEnough) {
                result.put(JSONArray().apply {
                    put(px)
                    put(py)
                })
                lastPx = px
                lastPy = py
            }

            if (result.length() >= maxPoints) break
            if (accumulated > metersRadius && result.length() >= 2) break
        }
        return result
    }
}
