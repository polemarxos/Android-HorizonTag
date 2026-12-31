package com.polemarxos.horizontag.core

import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** A place as it looks from where you stand. [az] and [alt] point at its top; [meters] is the distance (for an island: to its nearest coast). */
class Seen(val place: Place, val az: Double, val alt: Double, val meters: Double, val visible: Boolean,
    /** False when the summit itself is hidden and the tag points at a slope of the same mountain. */ val summit: Boolean = true) {
    val score = place.weight / (meters / 1000 + 5)
}

/** The view all around: a drawn picture and the line where land or sea meets the sky. */
class Panorama(val pixels: IntArray, val skyline: FloatArray) {
    companion object {
        const val STEP = 0.08
        const val W = 4500
        const val LOW = -30.0
        const val H = 750
    }
    fun skyAt(az: Double): Float = skyline[((az / STEP).toInt() % W + W) % W]
}

class Scene(val at: Spot, val ground: Double, val eye: Double, val items: List<Seen>, /** Country of the nearest town or village. */ val country: String = "") {
    val visible = items.filter { it.visible }
}

class Viewer(private val land: Terrain) {
    fun ground(s: Spot) = land.height(s.lat, s.lon).toDouble().coerceAtLeast(0.0)

    /** Terrain close to you is rough in the data (houses, trees): do not let it hide a mountain. */
    private fun near(d: Double) = if (d < 1500) 12 * (1 - d / 1500) else 0.0

    /** The highest angle of the land between you and a point [until] meters away. */
    fun horizon(at: Spot, eye: Double, az: Double, until: Double): Double {
        val p = Math.toRadians(at.lat); val sp = sin(p); val cp = cos(p); val b = Math.toRadians(az); val cb = cos(b); val sb = sin(b)
        var best = -90.0; var d = 150.0
        while (d < until) {
            val q = d / EARTH; val sq = sin(q); val cq = cos(q)
            val s = sp * cq + cp * sq * cb
            val h = land.height(Math.toDegrees(asin(s)), at.lon + Math.toDegrees(atan2(sb * sq * cp, cq - sp * s)))
            val a = (h - near(d) - eye - Geo.drop(d)) / d
            if (a > best) best = a
            d += max(90.0, d * 0.004)
        }
        return if (best == -90.0) best else Math.toDegrees(kotlin.math.atan(best))
    }

    /** Is the top of something [height] meters high in sight? A small allowance covers the coarseness of the terrain. */
    private fun sees(at: Spot, eye: Double, az: Double, d: Double, height: Double): Pair<Double, Boolean> {
        val alt = Geo.angle(eye, height, d)
        val slack = Math.toDegrees(18 / d) + 0.02
        return alt to (d < 400 || alt + slack >= horizon(at, eye, az, d - max(350.0, d * 0.02)))
    }

    fun look(p: Place, at: Spot, eye: Double): Seen? {
        if (p.kind == Kind.Island && p.coast != null) {
            val (shore, inside) = Geo.toOutline(at, p.coast.la, p.coast.lo)
            if (inside) return null
            var best: Seen? = null; var hidden: Seen? = null
            for ((s, h) in p.coast.tops) {
                val d = Geo.distance(at, s)
                val alt = Geo.angle(eye, h.toDouble(), d)
                if (best != null && alt <= best.alt) continue
                val az = Geo.bearing(at, s); val (_, ok) = sees(at, eye, az, d, h.toDouble())
                val seen = Seen(p, az, alt, minOf(shore, d), ok)
                if (ok) best = seen else if (hidden == null || alt > hidden.alt) hidden = seen
            }
            return best ?: hidden
        }
        val d = Geo.distance(at, p.spot)
        if (d < 60) return null
        val az = Geo.bearing(at, p.spot)
        val h = max(p.height.toDouble(), land.height(p.spot.lat, p.spot.lon).toDouble()) + if (p.kind == Kind.Village) 6 else 0
        val (alt, ok) = sees(at, eye, az, d, h)
        if (!ok && p.kind == Kind.Peak && p.coast != null) {
            var best: Seen? = null
            for ((s, t) in p.coast.tops) {
                val e = Geo.distance(at, s); val a = Geo.angle(eye, t.toDouble(), e)
                if (e < 400 || best != null && a <= best.alt) continue
                val z = Geo.bearing(at, s)
                if (sees(at, eye, z, e, t.toDouble()).second) best = Seen(p, z, a, d, true, false)
            }
            if (best != null) return best
        }
        return Seen(p, az, alt, d, ok)
    }

    fun scene(places: List<Place>, at: Spot, above: Double, maxKm: Int, minScore: Double = 2.5): Scene {
        // On a named summit its surveyed height is better than the terrain, which rounds summits off
        val summit = places.filter { it.kind == Kind.Peak && kotlin.math.abs(it.spot.lat - at.lat) < 0.002 && Geo.distance(at, it.spot) < 100 }.maxOfOrNull { it.height }
        val g = max(ground(at), summit?.toDouble() ?: 0.0); val eye = g + above
        val dLat = maxKm / 111.0; val dLon = dLat / cos(Math.toRadians(at.lat))
        val list = places.parallelStream().filter {
            val c = it.coast
            if (it.kind == Kind.Island && c != null) it.weight > 0 && Geo.distance(at, it.spot) / 1000 < maxKm + sqrt(c.area) * 2
            else kotlin.math.abs(it.spot.lat - at.lat) < dLat && kotlin.math.abs(it.spot.lon - at.lon) < dLon &&
                Geo.distance(at, it.spot) / 1000 < minOf(maxKm.toDouble(), it.weight / minScore)
        }.map { look(it, at, eye) }.filter { it != null && it.score >= minScore && it.meters / 1000 <= maxKm }.map { it!! }
            .sorted { a, b -> b.score.compareTo(a.score) }.collect(java.util.stream.Collectors.toList())
        val k = cos(Math.toRadians(at.lat))
        val home = places.filter { it.kind == Kind.Village }.minByOrNull { val y = it.spot.lat - at.lat; val x = (it.spot.lon - at.lon) * k; x * x + y * y }?.country.orEmpty()
        return Scene(at, g, eye, list, home)
    }

    /** Draws the land all around, column by column, from your feet to 200 km. */
    fun panorama(at: Spot, eye: Double): Panorama {
        val w = Panorama.W; val hh = Panorama.H
        val px = IntArray(w * hh); val sky = FloatArray(w)
        val dist = ArrayList<Double>(); var d0 = 60.0
        while (d0 < 200_000) { dist += d0; d0 += max(45.0, d0 * 0.0085) }
        val n = dist.size
        val sinD = DoubleArray(n) { sin(dist[it] / EARTH) }; val cosD = DoubleArray(n) { cos(dist[it] / EARTH) }
        val drop = DoubleArray(n) { Geo.drop(dist[it]) + near(dist[it]) }
        val haze = FloatArray(n) { (1 - exp(-dist[it] / 75_000)).toFloat() }
        val p = Math.toRadians(at.lat); val sp = sin(p); val cp = cos(p)
        java.util.stream.IntStream.range(0, 30).parallel().forEach { part ->
            var side = FloatArray(n); var cur = FloatArray(n)
            val from = part * w / 30; val to = (part + 1) * w / 30
            for (x in from - 1 until to) {
                val b = Math.toRadians(x * Panorama.STEP); val sb = sin(b); val cb = cos(b)
                var row = -1; var top = -90.0; var lastD = 0.0
                for (i in 0 until n) {
                    val s = sp * cosD[i] + cp * sinD[i] * cb
                    val h = land.height(Math.toDegrees(asin(s)), at.lon + Math.toDegrees(atan2(sb * sinD[i] * cp, cosD[i] - sp * s)))
                    cur[i] = h
                    if (x < from) continue
                    val a = (h - eye - drop[i]) / dist[i]
                    if (a <= top) continue
                    top = a
                    val r = ((Math.toDegrees(kotlin.math.atan(a)) - Panorama.LOW) / Panorama.STEP).toInt().coerceIn(-1, hh - 1)
                    if (r > row) {
                        val c = colour(h, (h - (if (i > 0) cur[i - 1] else h)) / (dist[i] - (if (i > 0) dist[i - 1] else 0.0)).toFloat(),
                            (h - side[i]) / (dist[i] * Panorama.STEP * Math.PI / 180).toFloat().coerceAtLeast(60f), haze[i])
                        // A darker edge where something far shows up behind something near
                        if (row >= 0 && lastD > 0 && dist[i] > lastD * 1.25 + 300) px[(hh - 1 - row) * w + x] = dim(px[(hh - 1 - row) * w + x], 0.72f)
                        for (y in row + 1..r) px[(hh - 1 - y) * w + x] = c
                        row = r
                    }
                    lastD = dist[i]
                }
                if (x >= from) {
                    sky[x] = Math.toDegrees(kotlin.math.atan(top)).toFloat()
                    if (row >= 0) px[(hh - 1 - row) * w + x] = dim(px[(hh - 1 - row) * w + x], 0.72f)
                }
                val t = side; side = cur; cur = t
            }
        }
        return Panorama(px, sky)
    }

    private fun mix(a: Int, b: Int, t: Float): Int {
        fun c(s: Int) = (((a shr s) and 255) * (1 - t) + ((b shr s) and 255) * t).toInt().coerceIn(0, 255) shl s
        return (255 shl 24) or c(16) or c(8) or c(0)
    }
    private fun dim(a: Int, k: Float) = mix(0, a, k)

    private fun colour(h: Float, slope: Float, side: Float, haze: Float): Int {
        val base = when {
            h <= 0.5f -> return mix(0x2F6F94, HAZE, haze * 0.8f)
            h < 500 -> mix(0x7C8B4F, 0x66793F, h / 500)
            h < 1300 -> mix(0x66793F, 0x8A7B58, (h - 500) / 800)
            else -> mix(0x8A7B58, 0xB9B2A6, ((h - 1300) / 900).coerceAtMost(1f))
        }
        val light = (0.86f + 0.55f * side - 0.22f * slope).coerceIn(0.5f, 1.25f)
        val lit = if (light <= 1) dim(base, light) else mix(base, 0xFFFFFF, light - 1)
        return mix(lit, HAZE, haze)
    }

    companion object { const val HAZE = 0xB7CBDA }
}
