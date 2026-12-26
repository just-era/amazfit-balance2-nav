package id.amazfit.navcompanion

import android.util.Xml
import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.util.GeoPoint
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.*

data class RouteWaypoint(
    val name: String,
    val location: GeoPoint,
    val elevationM: Double = Double.NaN,
    val shapeIndex: Int = 0
)

data class ElevationAheadInfo(
    val climbAheadM: Int,
    val descentAheadM: Int,
    val currentEleM: Int,
    val hasElevation: Boolean,
    val bins: IntArray // 20 pairs: [heightPct (0..100), gradeCode (0..4)]
)

data class NextWaypointInfo(
    val name: String,
    val distanceM: Int,
    val climbM: Int
)

/**
 * Handles GPX trail import (track + waypoints + elevation), free Open-Meteo elevation profile
 * enrichment, steepness-colored elevation bins, next waypoint calculation, and route reversal
 * for Auto "Heading Back" guidance.
 */
object GpxAndElevationManager {

    private const val USER_AGENT = "AmazfitNav/4.0 (+https://github.com/just-era/amazfit-balance2-nav)"
    private const val PROFILE_BINS = 20

    /**
     * Parses a standard GPX file (<trkpt>, <rtept>, <wpt>) into a full RouteResult
     * with elevations, waypoints, and auto-generated turn-by-turn steps.
     */
    fun parseGpx(
        inputStream: InputStream,
        fallbackName: String,
        targetMode: VehicleMode = VehicleMode.HIKE
    ): RouteResult? {
        val trackPts = mutableListOf<GeoPoint>()
        val trackEles = mutableListOf<Double>()
        val rawWaypoints = mutableListOf<RouteWaypoint>()
        var trackName = ""

        try {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(inputStream, null)

            var eventType = parser.eventType
            var inTrkPt = false
            var inWpt = false
            var inMetadata = false
            var curLat = 0.0
            var curLon = 0.0
            var curEle = Double.NaN
            var curName = ""

            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name?.lowercase(Locale.US) ?: ""
                        when (tag) {
                            "metadata" -> inMetadata = true
                            "trkpt", "rtept" -> {
                                curLat = parser.getAttributeValue(null, "lat")?.toDoubleOrNull() ?: Double.NaN
                                curLon = parser.getAttributeValue(null, "lon")?.toDoubleOrNull() ?: Double.NaN
                                curEle = Double.NaN
                                inTrkPt = !curLat.isNaN() && !curLon.isNaN()
                            }
                            "wpt" -> {
                                curLat = parser.getAttributeValue(null, "lat")?.toDoubleOrNull() ?: Double.NaN
                                curLon = parser.getAttributeValue(null, "lon")?.toDoubleOrNull() ?: Double.NaN
                                curEle = Double.NaN
                                curName = ""
                                inWpt = !curLat.isNaN() && !curLon.isNaN()
                            }
                            "ele" -> {
                                val v = safeNextText(parser).toDoubleOrNull()
                                if (v != null && (inTrkPt || inWpt)) {
                                    curEle = v
                                }
                            }
                            "name" -> {
                                val text = safeNextText(parser).trim()
                                if (inWpt && text.isNotEmpty()) {
                                    curName = text
                                } else if (!inTrkPt && !inWpt && trackName.isEmpty() && text.isNotEmpty() && !inMetadata) {
                                    trackName = text
                                } else if (inMetadata && trackName.isEmpty() && text.isNotEmpty()) {
                                    trackName = text
                                }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val tag = parser.name?.lowercase(Locale.US) ?: ""
                        when (tag) {
                            "metadata" -> inMetadata = false
                            "trkpt", "rtept" -> {
                                if (inTrkPt) {
                                    trackPts.add(GeoPoint(curLat, curLon))
                                    trackEles.add(curEle)
                                }
                                inTrkPt = false
                            }
                            "wpt" -> {
                                if (inWpt) {
                                    rawWaypoints.add(
                                        RouteWaypoint(
                                            name = curName.ifBlank { "Waypoint ${rawWaypoints.size + 1}" },
                                            location = GeoPoint(curLat, curLon),
                                            elevationM = curEle
                                        )
                                    )
                                }
                                inWpt = false
                            }
                        }
                    }
                }
                eventType = parser.next()
            }
        } catch (_: Exception) {
            return null
        }

        if (trackPts.size < 2) return null

        // Downsample very dense GPX tracks (> 1500 points) to keep watch & phone buttery smooth
        val stepStride = max(1, trackPts.size / 1200)
        val geom = mutableListOf<GeoPoint>()
        val eles = mutableListOf<Double>()
        for (i in trackPts.indices step stepStride) {
            geom.add(trackPts[i])
            eles.add(trackEles[i])
        }
        if (geom.last() != trackPts.last()) {
            geom.add(trackPts.last())
            eles.add(trackEles.last())
        }

        val cum = computeCumulativeMeters(geom)
        val totalDist = cum.lastOrNull() ?: 0.0
        val eleArray = DoubleArray(eles.size) { eles[it] }
        val hasValidEle = eleArray.any { !it.isNaN() }
        if (hasValidEle) {
            fillMissingElevations(eleArray)
        }

        val projectedWps = projectWaypoints(rawWaypoints, geom, eleArray, hasValidEle)
        val steps = generateTrailTurnSteps(geom, cum, trackName.ifBlank { fallbackName })
        val totalClimb = if (hasValidEle) computeTotalClimb(eleArray) else 0.0
        val durationSec = when (targetMode) {
            VehicleMode.MOTORCYCLE -> totalDist / 13.3 // ~48 km/h touring average
            VehicleMode.CAR -> totalDist / 15.0        // ~54 km/h
            VehicleMode.BIKE -> (totalDist / 5.2) + (totalClimb / 450.0) * 1800.0 // ~18.7 km/h + climb penalty
            VehicleMode.WALK -> totalDist / 1.3
            else -> (totalDist / 0.97) + (totalClimb / 600.0) * 3600.0 // Hiking + Naismith's rule
        }

        val label = trackName.ifBlank { fallbackName.removeSuffix(".gpx").removeSuffix(".GPX") }
        return RouteResult(
            mode = targetMode,
            geometry = geom,
            cumulativeMeters = cum,
            steps = steps,
            totalDistanceMeters = totalDist,
            totalDurationSeconds = durationSec,
            summaryLabel = "GPX: $label",
            engineUsed = "GPX Trail",
            elevations = if (hasValidEle) eleArray else DoubleArray(0),
            waypoints = projectedWps
        )
    }

    /**
     * Exports any planned or active RouteResult (with waypoints & elevations) to a standard GPX 1.1 XML string.
     */
    fun exportRouteToGpx(route: RouteResult, title: String): String {
        val safeTitle = escapeXml(title.ifBlank { "Amazfit Nav Route" })
        val sb = StringBuilder(route.geometry.size * 64 + 512)
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<gpx version=\"1.1\" creator=\"Amazfit &amp; Huawei Watch Nav v5.0\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        sb.append("  <metadata><name>").append(safeTitle).append("</name></metadata>\n")

        for (wp in route.waypoints) {
            sb.append(String.format(Locale.US, "  <wpt lat=\"%.6f\" lon=\"%.6f\">", wp.location.latitude, wp.location.longitude))
            if (!wp.elevationM.isNaN()) {
                sb.append(String.format(Locale.US, "<ele>%.1f</ele>", wp.elevationM))
            }
            sb.append("<name>").append(escapeXml(wp.name)).append("</name></wpt>\n")
        }

        sb.append("  <trk>\n    <name>").append(safeTitle).append("</name>\n    <trkseg>\n")
        val hasEle = route.elevations.size == route.geometry.size
        for (i in route.geometry.indices) {
            val pt = route.geometry[i]
            sb.append(String.format(Locale.US, "      <trkpt lat=\"%.6f\" lon=\"%.6f\">", pt.latitude, pt.longitude))
            if (hasEle && !route.elevations[i].isNaN()) {
                sb.append(String.format(Locale.US, "<ele>%.1f</ele>", route.elevations[i]))
            }
            sb.append("</trkpt>\n")
        }
        sb.append("    </trkseg>\n  </trk>\n</gpx>\n")
        return sb.toString()
    }

    private fun escapeXml(s: String): String {
        return s.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
    }

    private fun safeNextText(parser: XmlPullParser): String {
        return try {
            parser.nextText() ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Fetches real terrain elevation profile for any route using free Open-Meteo Elevation API
     * (no API key required) and interpolates smoothly across all geometry vertices.
     */
    fun enrichRouteWithElevation(route: RouteResult): RouteResult {
        if (route.elevations.size == route.geometry.size && route.elevations.isNotEmpty()) {
            val wps = if (route.waypoints.isEmpty()) {
                autoDetectSummitWaypoint(route.geometry, route.elevations)
            } else route.waypoints
            return route.copy(waypoints = wps)
        }
        val geom = route.geometry
        if (geom.size < 2) return route

        val sampleCount = min(75, geom.size)
        val sampleIndices = IntArray(sampleCount) { i ->
            if (sampleCount == 1) 0 else ((i.toDouble() / (sampleCount - 1)) * (geom.size - 1)).roundToInt()
        }

        val lats = sampleIndices.joinToString(",") { String.format(Locale.US, "%.5f", geom[it].latitude) }
        val lons = sampleIndices.joinToString(",") { String.format(Locale.US, "%.5f", geom[it].longitude) }
        val urlStr = "https://api.open-meteo.com/v1/elevation?latitude=$lats&longitude=$lons"

        var conn: HttpURLConnection? = null
        val sampledEles = DoubleArray(sampleCount) { Double.NaN }
        try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
                connectTimeout = 5000
                readTimeout = 6000
            }
            if (conn.responseCode in 200..299) {
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                val arr = JSONObject(text).optJSONArray("elevation")
                if (arr != null && arr.length() == sampleCount) {
                    for (i in 0 until sampleCount) {
                        sampledEles[i] = arr.optDouble(i, Double.NaN)
                    }
                }
            }
        } catch (_: Exception) {
            return route
        } finally {
            conn?.disconnect()
        }

        if (sampledEles.all { it.isNaN() }) return route
        fillMissingElevations(sampledEles)

        // Interpolate sampled elevations to every geometry vertex
        val fullEle = DoubleArray(geom.size)
        for (s in 0 until sampleCount - 1) {
            val idx0 = sampleIndices[s]
            val idx1 = sampleIndices[s + 1]
            val e0 = sampledEles[s]
            val e1 = sampledEles[s + 1]
            val span = (idx1 - idx0).coerceAtLeast(1)
            for (k in idx0..idx1) {
                val t = (k - idx0).toDouble() / span
                fullEle[k] = e0 + (e1 - e0) * t
            }
        }
        fullEle[geom.lastIndex] = sampledEles.last()

        val wps = if (route.waypoints.isEmpty()) {
            autoDetectSummitWaypoint(geom, fullEle)
        } else {
            route.waypoints
        }
        return route.copy(elevations = fullEle, waypoints = wps)
    }

    /**
     * Creates a reversed copy of the route for Auto "Heading Back" mode (guides user back to Start).
     */
    fun buildHeadingBackRoute(original: RouteResult, currentClosestIdx: Int): RouteResult {
        val sliceEnd = currentClosestIdx.coerceIn(1, original.geometry.lastIndex)
        val revGeom = original.geometry.subList(0, sliceEnd + 1).reversed()
        val cum = computeCumulativeMeters(revGeom)
        val totalDist = cum.lastOrNull() ?: 0.0

        val revEles = if (original.elevations.size == original.geometry.size) {
            val list = DoubleArray(revGeom.size)
            for (i in revGeom.indices) {
                list[i] = original.elevations[sliceEnd - i]
            }
            list
        } else {
            DoubleArray(0)
        }

        // Reverse waypoints that were already passed + add "Start" at the end
        val revWps = mutableListOf<RouteWaypoint>()
        for (wp in original.waypoints) {
            if (wp.shapeIndex in 1 until sliceEnd) {
                val newIdx = sliceEnd - wp.shapeIndex
                revWps.add(wp.copy(shapeIndex = newIdx))
            }
        }
        revWps.add(
            RouteWaypoint(
                name = "Start",
                location = revGeom.last(),
                elevationM = revEles.lastOrNull() ?: Double.NaN,
                shapeIndex = revGeom.lastIndex
            )
        )
        revWps.sortBy { it.shapeIndex }

        val steps = generateTrailTurnSteps(revGeom, cum, "Start")
        val speedMs = when (original.mode) {
            VehicleMode.HIKE -> 1.05
            VehicleMode.WALK -> 1.25
            VehicleMode.BIKE -> 5.2
            VehicleMode.MOTORCYCLE -> 13.3
            else -> 12.0
        }
        val durationSec = totalDist / speedMs

        return RouteResult(
            mode = original.mode,
            geometry = revGeom,
            cumulativeMeters = cum,
            steps = steps,
            totalDistanceMeters = totalDist,
            totalDurationSeconds = durationSec,
            summaryLabel = "Heading back → Start",
            engineUsed = original.engineUsed,
            elevations = revEles,
            waypoints = revWps,
            isHeadingBack = true
        )
    }

    /**
     * Computes steepness-colored elevation profile ahead of the user.
     * Each bin encodes [heightPct (0..100), gradeCode (0..4)]:
     *   0 = descent (green), 1 = easy <4% (green), 2 = moderate 4-8% (yellow),
     *   3 = hard 8-13% (orange), 4 = very steep >13% (red)
     */
    fun computeElevationAhead(route: RouteResult, closestIdx: Int): ElevationAheadInfo {
        val eles = route.elevations
        val cum = route.cumulativeMeters
        if (eles.size != route.geometry.size || eles.size < 2) {
            return ElevationAheadInfo(0, 0, 0, false, IntArray(0))
        }

        val startIdx = closestIdx.coerceIn(0, eles.lastIndex)
        var climb = 0.0
        var descent = 0.0
        // Apply light 1.5m hysteresis threshold to avoid GPS/DEM noise inflating climb
        var refEle = eles[startIdx]
        for (i in (startIdx + 1) until eles.size) {
            val diff = eles[i] - refEle
            if (diff >= 1.5) {
                climb += diff
                refEle = eles[i]
            } else if (diff <= -1.5) {
                descent += -diff
                refEle = eles[i]
            }
        }

        val startDist = cum.getOrElse(startIdx) { 0.0 }
        val totalDist = cum.lastOrNull() ?: startDist
        val remaining = (totalDist - startDist).coerceAtLeast(1.0)
        // Lookahead window: full remaining route up to 5 km for trail clarity
        val windowDist = min(remaining, 5000.0)

        val binEles = DoubleArray(PROFILE_BINS)
        val binGrades = IntArray(PROFILE_BINS)

        var cursor = startIdx
        for (b in 0 until PROFILE_BINS) {
            val targetD = startDist + (windowDist * b / (PROFILE_BINS - 1).coerceAtLeast(1))
            while (cursor < cum.lastIndex && cum[cursor] < targetD) {
                cursor++
            }
            binEles[b] = eles[cursor]
        }

        val minEle = binEles.minOrNull() ?: eles[startIdx]
        val maxEle = binEles.maxOrNull() ?: eles[startIdx]
        val spanEle = (maxEle - minEle).coerceAtLeast(15.0)
        val stepDist = (windowDist / (PROFILE_BINS - 1).coerceAtLeast(1)).coerceAtLeast(10.0)

        val outBins = IntArray(PROFILE_BINS * 2)
        for (b in 0 until PROFILE_BINS) {
            val hPct = (((binEles[b] - minEle) / spanEle) * 82.0 + 14.0).roundToInt().coerceIn(8, 100)
            val prevE = if (b > 0) binEles[b - 1] else binEles[b]
            val nextE = if (b < PROFILE_BINS - 1) binEles[b + 1] else binEles[b]
            val localDist = if (b == 0 || b == PROFILE_BINS - 1) stepDist else stepDist * 2.0
            val gradePct = ((nextE - prevE) / localDist) * 100.0

            val gradeCode = when {
                gradePct < 2.0 -> 1   // easy / flat / descent -> Green
                gradePct < 6.0 -> 2   // moderate -> Yellow
                gradePct < 11.0 -> 3  // steep -> Orange
                else -> 4             // very steep -> Red
            }
            outBins[b * 2] = hPct
            outBins[b * 2 + 1] = gradeCode
        }

        return ElevationAheadInfo(
            climbAheadM = climb.roundToInt(),
            descentAheadM = descent.roundToInt(),
            currentEleM = eles[startIdx].roundToInt(),
            hasElevation = true,
            bins = outBins
        )
    }

    /**
     * Finds the next waypoint ahead of current route index with distance & climb to that waypoint.
     */
    fun computeNextWaypoint(route: RouteResult, closestIdx: Int): NextWaypointInfo? {
        if (route.waypoints.isEmpty()) return null
        val cum = route.cumulativeMeters
        val eles = route.elevations
        val curDist = cum.getOrElse(closestIdx) { 0.0 }

        val wp = route.waypoints.firstOrNull { it.shapeIndex > closestIdx + 2 } ?: return null
        val wpDist = (cum.getOrElse(wp.shapeIndex) { curDist } - curDist).coerceAtLeast(0.0)

        var climbToWp = 0.0
        if (eles.size == route.geometry.size && wp.shapeIndex > closestIdx) {
            var ref = eles[closestIdx]
            for (i in (closestIdx + 1)..wp.shapeIndex.coerceAtMost(eles.lastIndex)) {
                val diff = eles[i] - ref
                if (diff >= 1.5) {
                    climbToWp += diff
                    ref = eles[i]
                } else if (diff <= -1.5) {
                    ref = eles[i]
                }
            }
        }

        return NextWaypointInfo(
            name = wp.name,
            distanceM = wpDist.roundToInt(),
            climbM = climbToWp.roundToInt()
        )
    }

    fun binsToJsonArray(bins: IntArray): JSONArray {
        val arr = JSONArray()
        for (v in bins) arr.put(v)
        return arr
    }

    private fun computeCumulativeMeters(geom: List<GeoPoint>): DoubleArray {
        val cum = DoubleArray(geom.size)
        var acc = 0.0
        for (i in 1 until geom.size) {
            acc += geom[i - 1].distanceToAsDouble(geom[i])
            cum[i] = acc
        }
        return cum
    }

    private fun fillMissingElevations(arr: DoubleArray) {
        var lastValid = arr.firstOrNull { !it.isNaN() } ?: 0.0
        for (i in arr.indices) {
            if (arr[i].isNaN()) {
                arr[i] = lastValid
            } else {
                lastValid = arr[i]
            }
        }
    }

    private fun computeTotalClimb(eles: DoubleArray): Double {
        if (eles.size < 2) return 0.0
        var climb = 0.0
        var ref = eles[0]
        for (i in 1 until eles.size) {
            val d = eles[i] - ref
            if (d >= 1.5) {
                climb += d
                ref = eles[i]
            } else if (d <= -1.5) {
                ref = eles[i]
            }
        }
        return climb
    }

    private fun projectWaypoints(
        raw: List<RouteWaypoint>,
        geom: List<GeoPoint>,
        eles: DoubleArray,
        hasEle: Boolean
    ): List<RouteWaypoint> {
        val out = mutableListOf<RouteWaypoint>()
        for (wp in raw) {
            val (idx, dist) = OsmRouter.findClosestPoint(wp.location, geom)
            if (dist <= 350.0) {
                val ele = if (!wp.elevationM.isNaN()) wp.elevationM else if (hasEle) eles[idx] else Double.NaN
                out.add(wp.copy(shapeIndex = idx, elevationM = ele))
            }
        }
        if (out.isEmpty() && hasEle) {
            out.addAll(autoDetectSummitWaypoint(geom, eles))
        }
        return out.sortedBy { it.shapeIndex }
    }

    private fun autoDetectSummitWaypoint(geom: List<GeoPoint>, eles: DoubleArray): List<RouteWaypoint> {
        if (geom.size < 4 || eles.size != geom.size) return emptyList()
        var maxIdx = 0
        var maxEle = eles[0]
        var minEle = eles[0]
        for (i in eles.indices) {
            if (eles[i] > maxEle) {
                maxEle = eles[i]
                maxIdx = i
            }
            if (eles[i] < minEle) minEle = eles[i]
        }
        if (maxEle - minEle < 40.0 || maxIdx <= 2) return emptyList()
        return listOf(
            RouteWaypoint(
                name = "Summit",
                location = geom[maxIdx],
                elevationM = maxEle,
                shapeIndex = maxIdx
            )
        )
    }

    /**
     * Synthesizes turn-by-turn steps from a GPX or reversed trail geometry by analyzing
     * bearing changes every ~35 meters.
     */
    private fun generateTrailTurnSteps(
        geom: List<GeoPoint>,
        cum: DoubleArray,
        destLabel: String
    ): List<NavStep> {
        val steps = mutableListOf<NavStep>()
        steps.add(
            NavStep(
                maneuver = "straight",
                streetName = destLabel,
                instruction = "Ikuti jalur menuju $destLabel",
                location = geom.first(),
                shapeIndex = 0,
                distanceMeters = 0.0,
                durationSeconds = 0.0
            )
        )

        var lastStepCum = 0.0
        for (i in 2 until geom.size - 2) {
            if (cum[i] - lastStepCum < 65.0) continue
            // Find point ~25m behind and ~25m ahead
            var backIdx = i - 1
            while (backIdx > 0 && cum[i] - cum[backIdx] < 25.0) backIdx--
            var fwdIdx = i + 1
            while (fwdIdx < geom.lastIndex && cum[fwdIdx] - cum[i] < 25.0) fwdIdx++

            val bIn = OsmRouter.bearingDegrees(geom[backIdx], geom[i])
            val bOut = OsmRouter.bearingDegrees(geom[i], geom[fwdIdx])
            var delta = (bOut - bIn + 540.0) % 360.0 - 180.0
            if (abs(delta) >= 42.0) {
                val (maneuver, instr) = when {
                    delta <= -120.0 -> "sharp-left" to "Belok tajam ke kiri"
                    delta <= -42.0 -> "turn-left" to "Belok kiri mengikuti jalur"
                    delta >= 120.0 -> "sharp-right" to "Belok tajam ke kanan"
                    else -> "turn-right" to "Belok kanan mengikuti jalur"
                }
                val segDist = cum[i] - lastStepCum
                steps.add(
                    NavStep(
                        maneuver = maneuver,
                        streetName = destLabel,
                        instruction = instr,
                        location = geom[i],
                        shapeIndex = i,
                        distanceMeters = segDist,
                        durationSeconds = segDist / 1.0
                    )
                )
                lastStepCum = cum[i]
            }
        }

        val finalSeg = (cum.lastOrNull() ?: 0.0) - lastStepCum
        steps.add(
            NavStep(
                maneuver = "arrive",
                streetName = destLabel,
                instruction = "Tiba di $destLabel",
                location = geom.last(),
                shapeIndex = geom.lastIndex,
                distanceMeters = finalSeg.coerceAtLeast(0.0),
                durationSeconds = (finalSeg / 1.0).coerceAtLeast(0.0)
            )
        )
        return steps
    }
}
