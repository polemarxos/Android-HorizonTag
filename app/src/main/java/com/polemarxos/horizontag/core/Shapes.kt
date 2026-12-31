package com.polemarxos.horizontag.core

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Which mountain or island every slope around you belongs to, and how each one looks against the land behind it.
 * [lines] holds the upper edge of each in degrees, one value for every column of the [Panorama]; NaN where it is not in sight.
 */
class Shapes(val lines: Map<Long, FloatArray>, private val at: (Spot) -> Long?) {
    /** The mountain or island that this place is part of. A small island counts before its mountain. */
    fun of(p: Place): Long = at(p.spot) ?: p.id

    companion object {
        private const val N = 1400
        /** Bigger islands are shown by their mountains. */
        private const val ISLAND = 2000f

        fun find(land: Terrain, places: List<Place>, here: Spot, eye: Double, km: Int): Shapes {
            val dy = 2 * km / 111.2 / N; val k = cos(Math.toRadians(here.lat)); val dx = dy / k
            val top = here.lat + dy * N / 2; val left = here.lon - dx * N / 2
            fun row(la: Double) = ((top - la) / dy).toInt()
            fun col(lo: Double) = ((lo - left) / dx).toInt()
            val h = ShortArray(N * N)
            java.util.stream.IntStream.range(0, N).parallel().forEach { r -> for (c in 0 until N) h[r * N + c] = max(0f, land.height(top - (r + 0.5) * dy, left + (c + 0.5) * dx)).toInt().toShort() }

            // The mountains, each at the highest cell next to its summit
            val names = places.filter { it.main && row(it.spot.lat) in 2 until N - 2 && col(it.spot.lon) in 2 until N - 2 }.sortedByDescending { it.weight }
            val seed = HashMap<Int, Int>()
            names.forEachIndexed { i, p ->
                val r = row(p.spot.lat); val c = col(p.spot.lon); var best = r * N + c
                for (a in -2..2) for (b in -2..2) ((r + a) * N + c + b).let { if (h[it] > h[best]) best = it }
                seed.putIfAbsent(best, i)
            }

            // From the highest cell down: every cell joins the mountain it leans on
            val count = IntArray(9001); for (v in h) count[v.toInt()]++
            var sum = 0; for (v in 9000 downTo 0) { val n = count[v]; count[v] = sum; sum += n }
            val order = IntArray(N * N); for (i in h.indices) order[count[h[i].toInt()]++] = i
            val up = IntArray(N * N) { -1 }; val own = IntArray(N * N) { -1 }; val peak = ShortArray(N * N)
            fun root(x: Int): Int { var i = x; while (up[i] != i) { up[i] = up[up[i]]; i = up[i] }; return i }
            // Same measure as for a mountain of its own: how much of its height is above the pass
            fun leans(summit: Short, pass: Short) = summit - pass < max(250.0, summit * 0.35)
            val near = IntArray(8)
            for (i in order) {
                if (h[i] <= 0) break
                val r = i / N; val c = i % N; var n = 0; var high = -1
                for (a in -1..1) for (b in -1..1) {
                    if (a == 0 && b == 0 || r + a !in 0 until N || c + b !in 0 until N) continue
                    val j = i + a * N + b
                    if (up[j] >= 0) { near[n++] = root(j); if (high < 0 || h[j] > h[high]) high = j }
                }
                up[i] = i; peak[i] = h[i]
                val s = seed[i]
                if (s != null) {
                    own[i] = s
                    // The nameless top it grew from is the same mountain
                    for (q in 0 until n) { val o = root(near[q]); if (own[o] == -1 && leans(peak[o], h[i])) { up[o] = i; if (peak[o] > peak[i]) peak[i] = peak[o] } }
                    continue
                }
                if (high < 0) continue
                var to = root(high); up[i] = to
                for (q in 0 until n) {
                    val o = root(near[q]); to = root(to)
                    if (o == to || own[o] != -1 && own[to] != -1) continue
                    val (free, other) = if (own[o] == -1 && (own[to] != -1 || peak[o] <= peak[to])) o to to else to to o
                    // A high top without a name of its own does not go to a neighbour across a valley
                    if (own[other] != -1 && !leans(peak[free], h[i])) own[free] = -2 else up[free] = other
                }
            }
            val owner = IntArray(N * N) { i -> if (up[i] < 0) -1 else own[root(i)].let { if (it >= 0 && h[i] > names[it].height * 0.22 && (h[i] > names[it].height * 0.6 || steep(h, i))) it else -1 } }

            // Small islands belong to themselves
            val islands = places.filter { it.kind == Kind.Island && it.coast!!.area < ISLAND && it.coast.la.size > 2 && !Geo.toOutline(here, it.coast.la, it.coast.lo).second }.sortedByDescending { it.coast!!.area }
            islands.forEachIndexed { n, p ->
                val la = p.coast!!.la; val lo = p.coast.lo
                for (r in max(0, row(la.max()))..minOf(N - 1, row(la.min()))) {
                    val y = top - (r + 0.5) * dy; val x = ArrayList<Double>()
                    for (i in la.indices) { val j = if (i == 0) la.size - 1 else i - 1; if ((la[i] > y) != (la[j] > y)) x += lo[i] + (y - la[i]) / (la[j] - la[i]) * (lo[j] - lo[i]) }
                    x.sort()
                    for (i in 0 until x.size - 1 step 2) for (c in max(0, col(x[i] - dx * 0.5))..minOf(N - 1, col(x[i + 1] + dx * 0.5))) if (h[r * N + c] > 0) owner[r * N + c] = names.size + n
                }
            }
            val ids = names.map { it.id } + islands.map { it.id }

            // What is in sight in every direction, and whose it is
            val w = Panorama.W; val dist = ArrayList<Double>(); var d0 = 150.0
            while (d0 < km * 1000.0) { dist += d0; d0 += max(60.0, d0 * 0.0085) }
            val p = Math.toRadians(here.lat); val sp = sin(p); val cp = cos(p)
            val tops = Array(w) { IntArray(0) to FloatArray(0) }
            java.util.stream.IntStream.range(0, w).parallel().forEach { x ->
                val b = Math.toRadians((x + 0.5) * Panorama.STEP); val sb = sin(b); val cb = cos(b)
                var best = -90.0; val who = LinkedHashMap<Int, Float>()
                for (d in dist) {
                    val q = d / EARTH; val sq = sin(q); val cq = cos(q); val s = sp * cq + cp * sq * cb
                    val la = Math.toDegrees(asin(s)); val lo = here.lon + Math.toDegrees(atan2(sb * sq * cp, cq - sp * s))
                    val g = land.height(la, lo); val a = (g - (if (d < 1500) 12 * (1 - d / 1500) else 0.0) - eye - Geo.drop(d)) / d
                    if (a <= best) continue
                    best = a
                    val r = row(la); val c = col(lo); if (g <= 0.5f || r !in 0 until N || c !in 0 until N) continue
                    val o = owner[r * N + c]; if (o >= 0) who[o] = Math.toDegrees(atan(a)).toFloat()
                }
                tops[x] = who.keys.toIntArray() to who.values.toFloatArray()
            }
            val lines = HashMap<Int, FloatArray>()
            for (x in 0 until w) { val (o, a) = tops[x]; for (i in o.indices) lines.getOrPut(o[i]) { FloatArray(w) { Float.NaN } }[x] = a[i] }
            val kept = lines.mapNotNull { (o, a) -> tidy(a)?.let { ids[o] to it } }.toMap()
            return Shapes(kept) { s -> val r = row(s.lat); val c = col(s.lon); if (r in 0 until N && c in 0 until N) owner[r * N + c].let { if (it >= 0) ids[it] else null } else null }
        }

        /** Not a plain: the land around rises or falls clearly. */
        private fun steep(h: ShortArray, i: Int): Boolean {
            val r = i / N; val c = i % N; if (r !in 2 until N - 2 || c !in 2 until N - 2) return false
            var lo = 9999; var hi = 0
            for (a in -2..2 step 2) for (b in -2..2 step 2) { val v = h[i + a * N + b].toInt(); if (v < lo) lo = v; if (v > hi) hi = v }
            return hi - lo >= 45
        }

        /** Closes gaps of a few columns and drops crumbs. */
        private fun tidy(a: FloatArray): FloatArray? {
            val n = a.size; val out = a.copyOf(); var i = 0
            while (i < n) {
                if (!a[i].isNaN()) { i++; continue }
                var j = i; while (j < n && a[j].isNaN()) j++
                if (i > 0 && j < n && j - i <= 12 && abs(a[i - 1] - a[j]) < 0.3f) for (k in i until j) out[k] = a[i - 1] + (a[j] - a[i - 1]) * (k - i + 1) / (j - i + 1)
                i = j
            }
            i = 0; var left = 0
            while (i < n) {
                if (out[i].isNaN()) { i++; continue }
                var j = i + 1; while (j < n && !out[j].isNaN() && abs(out[j] - out[j - 1]) < 0.8f) j++
                if (j - i < 6) for (k in i until j) out[k] = Float.NaN else left += j - i
                i = j
            }
            return if (left < 6) null else out
        }
    }
}

object Hues {
    val palette = intArrayOf(0xFFFF9A3C.toInt(), 0xFF35C9FF.toInt(), 0xFFFF6FCF.toInt(), 0xFFA6E34B.toInt(), 0xFFB79BFF.toInt(), 0xFFFF6B5E.toInt(), 0xFF3FE0B8.toInt(), 0xFFFFE14D.toInt())

    /** A colour for each mountain or island, different from the ones next to it. */
    fun assign(at: Map<Long, Double>): Map<Long, Int> {
        val out = LinkedHashMap<Long, Int>(); val done = ArrayList<Pair<Double, Int>>()
        for ((id, az) in at.entries.sortedBy { it.value }) {
            val c = palette.indices.maxByOrNull { i -> (done.filter { it.second == i }.minOfOrNull { abs(Geo.turn(it.first, az)) } ?: 360.0) - i * 0.001 }!!
            done += az to c; out[id] = palette[c]
        }
        return out
    }
}
