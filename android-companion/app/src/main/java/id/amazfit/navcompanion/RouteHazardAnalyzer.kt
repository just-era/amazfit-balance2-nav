package id.amazfit.navcompanion

import kotlin.math.abs
import kotlin.math.roundToInt

enum class HazardType {
    HAIRPIN_LEFT,
    HAIRPIN_RIGHT,
    SHARP_LEFT,
    SHARP_RIGHT,
    EXTREME_DESCENT,
    STEEP_CLIMB
}

data class RouteHazard(
    val type: HazardType,
    val distanceM: Int,
    val severityValue: Int, // turn angle in degrees OR grade %
    val shortTitle: String,
    val speechText: String
)

/**
 * Real-time Touring & Mountain Road Safety Analyzer:
 * Scans 60m..320m ahead along the active route geometry & elevation profile
 * to warn riders/drivers about sharp curves, hairpins, extreme descents, and steep climbs.
 */
object RouteHazardAnalyzer {

    fun analyzeAhead(route: RouteResult, closestIdx: Int): RouteHazard? {
        val pts = route.geometry
        if (pts.size < 4 || closestIdx < 0 || closestIdx >= pts.size - 2) return null

        // 1. Check Extreme Descent / Steep Climb ahead (80m..320m) if elevation profile exists
        var bestSlopeHazard: RouteHazard? = null
        val eles = route.elevations
        if (eles.size == pts.size) {
            var distAccum = 0.0
            var windowStartIdx = -1
            var windowStartDist = 0.0

            for (i in closestIdx until pts.size - 1) {
                val seg = pts[i].distanceToAsDouble(pts[i + 1])
                distAccum += seg
                if (distAccum < 50.0) continue
                if (distAccum > 340.0) break

                if (windowStartIdx < 0) {
                    windowStartIdx = i
                    windowStartDist = distAccum
                    continue
                }

                val spanDist = distAccum - windowStartDist
                if (spanDist >= 75.0) {
                    val e1 = eles[windowStartIdx]
                    val e2 = eles[i + 1]
                    if (!e1.isNaN() && !e2.isNaN()) {
                        val gradePct = ((e2 - e1) / spanDist) * 100.0
                        if (gradePct <= -8.0) {
                            val pctInt = abs(gradePct).roundToInt()
                            val dM = windowStartDist.roundToInt()
                            bestSlopeHazard = RouteHazard(
                                type = HazardType.EXTREME_DESCENT,
                                distanceM = dM,
                                severityValue = pctInt,
                                shortTitle = "⚠️ Turunan Ekstrem -${pctInt}% (${dM}m)",
                                speechText = "Perhatian, $dM meter lagi turunan ekstrem $pctInt persen, jaga rem dan gunakan gigi rendah"
                            )
                            break
                        } else if (gradePct >= 11.0 && bestSlopeHazard == null) {
                            val pctInt = gradePct.roundToInt()
                            val dM = windowStartDist.roundToInt()
                            bestSlopeHazard = RouteHazard(
                                type = HazardType.STEEP_CLIMB,
                                distanceM = dM,
                                severityValue = pctInt,
                                shortTitle = "⛰️ Tanjakan Curam +${pctInt}% (${dM}m)",
                                speechText = "Hati-hati, $dM meter lagi tanjakan curam $pctInt persen"
                            )
                        }
                    }
                    // Slide window forward
                    windowStartIdx = i
                    windowStartDist = distAccum
                }
            }
        }

        // 2. Check Sharp Curve / Hairpin ahead (55m..260m)
        var bestCurveHazard: RouteHazard? = null
        var distFromUser = 0.0
        for (i in closestIdx until pts.size - 2) {
            val seg = pts[i].distanceToAsDouble(pts[i + 1])
            distFromUser += seg
            if (distFromUser < 55.0) continue
            if (distFromUser > 260.0) break

            // Find an anchor point ~25-40m before vertex i+1 and ~25-40m after vertex i+1
            val beforeIdx = walkBackMeters(pts, i + 1, 30.0, closestIdx)
            val afterIdx = walkForwardMeters(pts, i + 1, 30.0)
            if (beforeIdx == i + 1 || afterIdx == i + 1) continue

            val bIn = OsmRouter.bearingDegrees(pts[beforeIdx], pts[i + 1])
            val bOut = OsmRouter.bearingDegrees(pts[i + 1], pts[afterIdx])
            val signedDelta = normalizeSignedAngle(bOut - bIn)
            val absDelta = abs(signedDelta)

            if (absDelta >= 62.0) {
                val degInt = absDelta.roundToInt()
                val dM = distFromUser.roundToInt()
                val isRight = signedDelta > 0
                val isHairpin = absDelta >= 108.0
                val type = when {
                    isHairpin && isRight -> HazardType.HAIRPIN_RIGHT
                    isHairpin -> HazardType.HAIRPIN_LEFT
                    isRight -> HazardType.SHARP_RIGHT
                    else -> HazardType.SHARP_LEFT
                }
                val dirWord = if (isRight) "kanan" else "kiri"
                val title = if (isHairpin) "⚠️ Tikungan Patah ${dirWord.replaceFirstChar { it.uppercase() }} (${dM}m)"
                else "⚠️ Tikungan Tajam ${dirWord.replaceFirstChar { it.uppercase() }} (${dM}m)"
                val speech = if (isHairpin) "Hati-hati, $dM meter lagi tikungan patah ke $dirWord, pelankan kendaraan"
                else "Hati-hati, $dM meter lagi tikungan tajam ke $dirWord"

                bestCurveHazard = RouteHazard(type, dM, degInt, title, speech)
                break
            }
        }

        // Prioritize Extreme Descent if within 220m, else whichever hazard is closer!
        return when {
            bestSlopeHazard != null && bestCurveHazard != null -> {
                if (bestSlopeHazard.type == HazardType.EXTREME_DESCENT && bestSlopeHazard.distanceM <= 220) {
                    bestSlopeHazard
                } else if (bestCurveHazard.distanceM <= bestSlopeHazard.distanceM) {
                    bestCurveHazard
                } else {
                    bestSlopeHazard
                }
            }
            bestCurveHazard != null -> bestCurveHazard
            else -> bestSlopeHazard
        }
    }

    private fun walkBackMeters(pts: List<org.osmdroid.util.GeoPoint>, fromIdx: Int, targetM: Double, minIdx: Int): Int {
        var acc = 0.0
        var idx = fromIdx
        while (idx > minIdx && acc < targetM) {
            acc += pts[idx].distanceToAsDouble(pts[idx - 1])
            idx--
        }
        return idx
    }

    private fun walkForwardMeters(pts: List<org.osmdroid.util.GeoPoint>, fromIdx: Int, targetM: Double): Int {
        var acc = 0.0
        var idx = fromIdx
        while (idx < pts.size - 1 && acc < targetM) {
            acc += pts[idx].distanceToAsDouble(pts[idx + 1])
            idx++
        }
        return idx
    }

    private fun normalizeSignedAngle(deg: Double): Double {
        var d = ((deg + 180.0) % 360.0)
        if (d < 0) d += 360.0
        return d - 180.0
    }
}
