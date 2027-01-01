package com.polemarxos.horizontag.core

import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

/** A small grey camera picture, 0..255. */
class Grey(val w: Int, val h: Int, val v: FloatArray)

/** How far the compass is off: degrees to add to its direction and to the height of the line. */
class Fix(val az: Double, val alt: Double, /** Part of the line that lies on a real edge, -0.5..1. */ val score: Double, /** The best score somewhere else. */ val rival: Double, /** Part of the line inside the picture. */ val seen: Double) {
    /** Clear enough to correct the compass without asking. A big correction needs a clearer picture. */
    val sure get() = clear(0.45, 0.11)
    /** Good enough when you asked for it and see the result. */
    val fair get() = clear(0.38, 0.06)
    private fun clear(least: Double, lead: Double) = seen >= 0.35 && score >= least && score - rival >= lead + abs(az) * 0.002 + abs(alt) * 0.01
    fun near(o: Fix) = abs(az - o.az) < 0.8 && abs(alt - o.alt) < 0.6
}

/** Finds where the computed skyline lies in the camera picture, so the compass can be corrected. */
object Fit {
    private const val WIDE = 25.0
    private const val TALL = 3.5

    /** [r] is the pose as in the compass, [shift] the magnetic declination, [f] the focal length in pixels of [g]. */
    fun find(g: Grey, r: FloatArray, shift: Double, f: Double, sky: (Double) -> Float): Fix? {
        val l = hypot(r[6], r[7]); if (l < 0.35f) return null
        val ux = r[6] / l; val uy = -r[7] / l
        val edge = edges(g, ux, uy)
        val head = Math.toDegrees(kotlin.math.atan2(-r[2].toDouble(), -r[5].toDouble())) + shift
        val span = Math.toDegrees(atan(hypot(g.w.toDouble(), g.h.toDouble()) / 2 / f))
        val px = Math.toRadians(1.0) * f
        val stepAz = max(0.15, 1.0 / px); val stepAlt = max(0.1, 1.0 / px)
        val na = (WIDE / stepAz).toInt(); val nh = (TALL / stepAlt).toInt()
        val stepLine = max(0.1, 1.5 / px)
        val scores = Array(2 * na + 1) { DoubleArray(2 * nh + 1) { -1.0 } }; val parts = Array(2 * na + 1) { DoubleArray(2 * nh + 1) }
        // How much of the line can be in the picture at most
        val most = max(hypot(g.w * uy, g.h * ux), 1f) / 1.5
        val n = (2 * (span + 2) / stepLine).toInt(); val xs = FloatArray(n); val ys = FloatArray(n)
        for (i in -na..na) {
            val d = i * stepAz; var k = 0
            for (j in 0 until n) {
                val seen = head - span - 2 + j * stepLine; val az = seen + d
                val alt = Math.toRadians(sky((az % 360 + 360) % 360).toDouble()); val a = Math.toRadians(seen - shift)
                val e = sin(a) * cos(alt); val m = cos(a) * cos(alt); val u = sin(alt)
                val z = -(r[2] * e + r[5] * m + r[8] * u); if (z < 0.3) continue
                xs[k] = (g.w / 2 + f * (r[0] * e + r[3] * m + r[6] * u) / z).toFloat(); ys[k] = (g.h / 2 - f * (r[1] * e + r[4] * m + r[7] * u) / z).toFloat(); k++
            }
            for (t in -nh..nh) {
                val up = (f * tan(Math.toRadians(t * stepAlt))).toFloat(); var sum = 0.0; var c = 0
                for (j in 0 until k) {
                    val x = (xs[j] + ux * up).roundToInt(); val y = (ys[j] + uy * up).roundToInt()
                    if (x < 0 || y < 0 || x >= g.w || y >= g.h) continue
                    val v = edge[y * g.w + x]; if (v.isNaN()) continue
                    sum += v; c++
                }
                val part = c / most; parts[i + na][t + nh] = part
                if (part >= 0.25 && c >= 40) scores[i + na][t + nh] = sum / c
            }
        }
        var bi = -1; var bt = 0; var best = -1.0
        for (i in scores.indices) for (t in scores[i].indices) if (scores[i][t] > best) { best = scores[i][t]; bi = i; bt = t }
        if (bi < 0) return null
        // At the end of the range the real place may be outside it
        if (bi == 0 || bi == 2 * na || bt == 0 || bt == 2 * nh) return null
        var rival = -1.0
        for (i in scores.indices) for (t in scores[i].indices) if (abs(i - bi) * stepAz > 3.0 || abs(t - bt) * stepAlt > 1.5) rival = max(rival, scores[i][t])
        return Fix((bi - na) * stepAz, (bt - nh) * stepAlt, best, rival, parts[bi][bt].coerceAtMost(1.0))
    }

    /** How much brighter it is just above each point than just below: sky over land gives up to 1. */
    private fun edges(g: Grey, ux: Float, uy: Float): FloatArray {
        val out = FloatArray(g.w * g.h) { Float.NaN }
        fun off(k: Float) = (ux * k).roundToInt() to (uy * k).roundToInt()
        val a = listOf(off(1.5f), off(2.5f), off(3.5f)); val m = 4
        for (y in m until g.h - m) for (x in m until g.w - m) {
            var s = 0f; for ((dx, dy) in a) s += g.v[(y + dy) * g.w + x + dx] - g.v[(y - dy) * g.w + x - dx]
            out[y * g.w + x] = (s / 3 / CONTRAST).coerceIn(-0.5f, 1f)
        }
        return out
    }
    private const val CONTRAST = 14f
}
