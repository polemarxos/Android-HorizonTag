package com.polemarxos.horizontag.core

import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

const val EARTH = 6_371_000.0
/** Light bends down a little: distant land looks higher than plain geometry says. */
const val REFRACTION = 0.13

data class Spot(val lat: Double, val lon: Double)

object Geo {
    fun distance(a: Spot, b: Spot): Double {
        val p1 = Math.toRadians(a.lat); val p2 = Math.toRadians(b.lat)
        val s = sin((p2 - p1) / 2); val t = sin(Math.toRadians(b.lon - a.lon) / 2)
        return 2 * EARTH * asin(sqrt(s * s + cos(p1) * cos(p2) * t * t).coerceAtMost(1.0))
    }

    /** Degrees from true north, 0..360. */
    fun bearing(a: Spot, b: Spot): Double {
        val p1 = Math.toRadians(a.lat); val p2 = Math.toRadians(b.lat); val d = Math.toRadians(b.lon - a.lon)
        return (Math.toDegrees(atan2(sin(d) * cos(p2), cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(d))) + 360) % 360
    }

    fun ahead(a: Spot, bearing: Double, meters: Double): Spot {
        val p = Math.toRadians(a.lat); val b = Math.toRadians(bearing); val d = meters / EARTH
        val s = sin(p) * cos(d) + cos(p) * sin(d) * cos(b)
        return Spot(Math.toDegrees(asin(s)), a.lon + Math.toDegrees(atan2(sin(b) * sin(d) * cos(p), cos(d) - sin(p) * s)))
    }

    /** How far the curved Earth drops away at this distance, meters. */
    fun drop(d: Double) = d * d * (1 - REFRACTION) / (2 * EARTH)

    /** Degrees above (+) or below (-) eye level. */
    fun angle(eye: Double, height: Double, d: Double) = Math.toDegrees(atan((height - eye - drop(d)) / d))

    /** Signed smallest turn from [from] to [to], -180..180. */
    fun turn(from: Double, to: Double) = ((to - from) % 360 + 540) % 360 - 180

    /** Shortest distance to an outline, and whether the spot is inside it. */
    fun toOutline(s: Spot, la: DoubleArray, lo: DoubleArray): Pair<Double, Boolean> {
        val k = cos(Math.toRadians(s.lat)); val m = Math.toRadians(1.0) * EARTH
        var best = Double.MAX_VALUE; var inside = false
        for (i in la.indices) {
            val j = if (i == 0) la.size - 1 else i - 1
            val x1 = (lo[j] - s.lon) * k * m; val y1 = (la[j] - s.lat) * m; val x2 = (lo[i] - s.lon) * k * m; val y2 = (la[i] - s.lat) * m
            val dx = x2 - x1; val dy = y2 - y1; val l = dx * dx + dy * dy
            val t = if (l == 0.0) 0.0 else (-(x1 * dx + y1 * dy) / l).coerceIn(0.0, 1.0)
            val q = (x1 + t * dx) * (x1 + t * dx) + (y1 + t * dy) * (y1 + t * dy)
            if (q < best) best = q
            if ((y1 > 0) != (y2 > 0) && 0 < (x2 - x1) * (0 - y1) / (y2 - y1) + x1) inside = !inside
        }
        return sqrt(best) to inside
    }
}
