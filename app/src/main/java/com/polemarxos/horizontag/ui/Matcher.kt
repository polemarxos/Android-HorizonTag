package com.polemarxos.horizontag.ui

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.core.graphics.scale
import com.polemarxos.horizontag.core.Fit
import com.polemarxos.horizontag.core.Fix
import com.polemarxos.horizontag.core.Geo
import com.polemarxos.horizontag.core.Grey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** Looks for the mountains in the camera picture and corrects the compass. Pictures stay in memory and are not kept. */
class Matcher {
    private var turned = 0.0
    private var at = 0L

    /** Runs while the camera is open. Only looks when the phone is held still, and rests after a good match. */
    suspend fun watch(m: Model, cam: Cam, focal: () -> Float) {
        var before: Fix? = null; var wait = 600L
        while (true) {
            delay(wait)
            val head = m.compass.azimuth(); val now = SystemClock.elapsedRealtime()
            if (m.fitted && abs(Geo.turn(head, turned)) < 12 && now - at < 20_000) { wait = 600; continue }
            if (!still(m)) { before = null; wait = 400; continue }
            val x = look(m, cam, focal())
            if (x == null || !x.sure) { before = null; wait = (wait + 400).coerceAtMost(2500); continue }
            // Twice the same answer before anything moves
            if (before?.near(x) != true) { before = x; wait = 500; continue }
            before = null; wait = 600
            turned = head; at = SystemClock.elapsedRealtime()
            move(m, x); m.fitted = true
        }
    }

    /** You asked for it: a few tries, also with a less clear picture. */
    suspend fun once(m: Model, cam: Cam, focal: Float): Boolean {
        repeat(4) {
            val x = look(m, cam, focal)
            if (x != null && x.fair) { move(m, x); turned = m.compass.azimuth(); at = SystemClock.elapsedRealtime(); m.byHand = false; m.fitted = true; return true }
            delay(400)
        }
        return false
    }

    private suspend fun still(m: Model): Boolean {
        val a = m.compass.r.copyOf(); delay(180); val b = m.compass.r
        return a.indices.all { abs(a[it] - b[it]) < 0.012f }
    }

    private suspend fun look(m: Model, cam: Cam, focal: Float): Fix? {
        val pano = m.pano ?: return null; val full = cam.view?.bitmap ?: return null
        val r = m.compass.r.copyOf(); val shift = m.declination()
        return withContext(Dispatchers.Default) {
            val long = maxOf(full.width, full.height); val g = grey(full)
            Fit.find(g, r, shift, focal * maxOf(g.w, g.h).toDouble() / long) { pano.skyAt(it) }
        }
    }

    private suspend fun move(m: Model, x: Fix) {
        val az = m.fixAz; val alt = m.fixAlt; val n = 12
        if (abs(x.az - az) < 0.25 && abs(x.alt - alt) < 0.2) return
        for (i in 1..n) { val k = i / n.toFloat(); m.fixAz = az + (x.az.toFloat() - az) * k; m.fixAlt = alt + (x.alt.toFloat() - alt) * k; delay(16) }
    }

    companion object {
        private const val LONG = 400
        /** Small and grey, each point the mean of four. */
        fun grey(b: Bitmap): Grey {
            val k = LONG.toFloat() / maxOf(b.width, b.height); val w = (b.width * k).toInt(); val h = (b.height * k).toInt()
            val s = b.scale(w * 2, h * 2); val p = IntArray(w * h * 4); s.getPixels(p, 0, w * 2, 0, 0, w * 2, h * 2)
            val v = FloatArray(w * h)
            for (i in p.indices) { val c = p[i]; v[i / (w * 2) / 2 * w + i % (w * 2) / 2] += ((c shr 16 and 255) + (c shr 8 and 255) + (c and 255)) / 12f }
            return Grey(w, h, v)
        }
    }
}
