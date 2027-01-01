package com.polemarxos.horizontag

import com.polemarxos.horizontag.core.*
import com.polemarxos.horizontag.ui.Compass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

class FitTests {
    private val spots = mapOf("Lycabettus" to Spot(37.9819, 23.7431), "Thessaloniki" to Spot(40.6264, 22.9484), "Heraklion" to Spot(35.3430, 25.1340), "Patras" to Spot(38.2466, 21.7346),
        "Ioannina" to Spot(39.6700, 20.8560), "Kalamata" to Spot(37.0230, 22.1140), "Chania" to Spot(35.5180, 24.0180), "Naxos" to Spot(37.1050, 25.3750), "Volos" to Spot(39.3560, 22.9500), "Limassol" to Spot(34.6750, 33.0440))
    private val panos by lazy { spots.mapValues { (_, s) -> val a = CoreTests.atlas; val v = Viewer(a.land); v.panorama(s, v.ground(s) + 8) } }

    /** A made up photo: pale sky, darker land, houses and poles in front, grain. */
    private fun photo(p: Panorama, az: Double, alt: Double, roll: Double, w: Int, h: Int, f: Double, haze: Double, clutter: Int, seed: Int): Pair<Grey, FloatArray> {
        val r = FloatArray(9); Compass.pose(r, az, alt)
        if (roll != 0.0) { val c = cos(Math.toRadians(roll)).toFloat(); val s = sin(Math.toRadians(roll)).toFloat(); for (i in 0..2) { val x = r[i * 3]; val y = r[i * 3 + 1]; r[i * 3] = x * c + y * s; r[i * 3 + 1] = -x * s + y * c } }
        val rnd = java.util.Random(seed.toLong()); val v = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val cx = (x - w / 2) / f; val cy = -(y - h / 2) / f
            val e = r[0] * cx + r[1] * cy - r[2]; val n = r[3] * cx + r[4] * cy - r[5]; val u = r[6] * cx + r[7] * cy - r[8]
            val a = (Math.toDegrees(kotlin.math.atan2(e, n)) + 360) % 360; val b = Math.toDegrees(atan(u / kotlin.math.hypot(e, n)))
            val s = p.skyAt(a)
            v[y * w + x] = ((if (b > s) 200 - b else 200 - haze - (s - b).coerceAtMost(10.0) * 3 + 9 * sin(a * 3 + b * 5)) + rnd.nextGaussian() * 4).toFloat()
        }
        repeat(clutter) {
            val tall = rnd.nextBoolean(); val bw = if (tall) 3 + rnd.nextInt(10) else 20 + rnd.nextInt(w / 4); val bh = if (tall) h else 20 + rnd.nextInt(h / 3)
            val x0 = rnd.nextInt(w); val y0 = if (tall) 0 else h / 2 - rnd.nextInt(h / 10) + rnd.nextInt(h / 4); val c = 30 + rnd.nextInt(200)
            for (y in y0 until minOf(h, y0 + bh)) for (x in x0 until minOf(w, x0 + bw)) v[y * w + x] = c.toFloat()
        }
        return Grey(w, h, v) to r
    }

    @Test fun findsTheError() {
        var sure = 0; var all = 0; var wrong = 0; var fair = 0; var off = 0; var hit = 0; val rnd = java.util.Random(5)
        for ((name, p) in panos) for (az in 0 until 360 step 30) for (kind in 0..1) {
            val upright = kind == 0; val w = if (upright) 216 else 400; val h = if (upright) 400 else 216
            val f = 200 / tan(Math.toRadians(35.0))
            val err = rnd.nextDouble() * 30 - 15; val tilt = rnd.nextDouble() * 2 - 1
            val (g, _) = photo(p, az.toDouble(), 1.0, 2.0, w, h, f, 10.0 + rnd.nextInt(50), 5, az + kind)
            // The compass believes it looks [err] to the side of the truth
            val (_, r) = photo(p, az - err, 1.0 - tilt, 2.0, 1, 1, f, 10.0, 0, 1)
            val t = System.nanoTime(); val x = Fit.find(g, r, 0.0, f) { p.skyAt(it) }; val ms = (System.nanoTime() - t) / 1_000_000
            all++
            if (x != null) { val good = Math.abs(x.az - err) <= 1 && Math.abs(x.alt + tilt) <= 0.7; if (good) hit++; if (x.fair) { fair++; if (!good) off++ } }
            if (x != null && x.sure) { sure++; val bad = Math.abs(x.az - err) > 1 || Math.abs(x.alt + tilt) > 0.7; if (bad) wrong++
                if (bad || all % 40 == 0) println("$name $az upright=$upright err %.1f %.1f -> %.1f %.1f score %.2f rival %.2f seen %.2f $ms ms".format(err, tilt, x.az, x.alt, x.score, x.rival, x.seen)) }
        }
        println("sure $sure of $all, wrong $wrong, fair $fair, off $off, best is right $hit")
        assertEquals(0, wrong); assertTrue(sure > all / 6)
    }

    /** A skyline that is not the one in the picture must not be accepted. */
    @Test fun refusesAnotherView() {
        var sure = 0; var all = 0; val f = 200 / tan(Math.toRadians(35.0)); val names = panos.keys.toList()
        for ((i, n) in names.withIndex()) for (az in 0 until 360 step 20) {
            val (g, r) = photo(panos.getValue(n), az.toDouble(), 1.0, 0.0, 400, 216, f, 40.0, 5, az)
            val o = panos.getValue(names[(i + 3) % names.size]); val x = Fit.find(g, r, 0.0, f) { o.skyAt(it) }; all++
            if (x != null && x.sure) { sure++; println("$n $az %.1f %.1f score %.2f rival %.2f seen %.2f".format(x.az, x.alt, x.score, x.rival, x.seen)) }
        }
        println("taken by mistake $sure of $all"); assertTrue(sure <= all / 90)
    }

    /** A real photo kept outside the project. */
    @Test fun realPhoto() {
        val file = System.getenv("PHOTO")?.let(::File) ?: return
        val l = file.readLines(); val (w, h, s, bw, bh) = l[0].split(' ').map { it.toInt() }; val g = Grey(w, h, l[1].split(' ').map { it.toFloat() }.toFloatArray()); val ys = l[2].split(' ').map { it.toFloat() }
        val f = bw / 2 / tan(Math.toRadians(34.0)); val r = FloatArray(9); Compass.pose(r, 45.0, 0.0)
        fun line(az: Double): Float { val a = ((az - 45 + 540) % 360) - 180; val x = (bw / 2 + f * tan(Math.toRadians(a.coerceIn(-60.0, 60.0)))).toInt().coerceIn(0, bw - 1)
            return Math.toDegrees(atan((bh / 2 - ys[x]) / f * cos(Math.toRadians(a.coerceIn(-60.0, 60.0))))).toFloat() }
        val x = Fit.find(g, r, 0.0, f / s, ::line)!!; println("PHOTO %.1f %.1f score %.2f rival %.2f seen %.2f sure ${x.sure}".format(x.az, x.alt, x.score, x.rival, x.seen))
        var bad = 0; var all = 0; var loose = 0
        for ((n, p) in panos) for (az in 0 until 360 step 10) { Compass.pose(r, az.toDouble(), 0.0); val y = Fit.find(g, r, 0.0, f / s) { p.skyAt(it) } ?: continue; all++; if (y.fair) loose++; if (y.sure) { bad++; println("  false $n $az score %.2f rival %.2f seen %.2f".format(y.score, y.rival, y.seen)) } }
        println("PHOTO false $bad loose $loose of $all"); assertTrue(x.sure)
    }
}
