package com.polemarxos.horizontag.ui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import com.polemarxos.horizontag.core.Kind
import com.polemarxos.horizontag.core.Panorama
import com.polemarxos.horizontag.core.Seen
import com.polemarxos.horizontag.core.Shapes
import com.polemarxos.horizontag.core.Tag
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.tan

/** Turns directions into screen points. [shift] is magnetic declination plus your own correction, degrees. */
class Lens(private val r: FloatArray, private val shift: Double, private val lift: Double, val w: Float, val h: Float, val f: Float) {
    val pxPerDeg = f * (Math.PI / 180).toFloat()
    /** Screen direction of "up". */
    val ux: Float; val uy: Float
    init { val l = hypot(r[6], r[7]); if (l < 0.05f) { ux = 0f; uy = -1f } else { ux = r[6] / l; uy = -r[7] / l } }
    val roll = Math.toDegrees(atan2(ux.toDouble(), -uy.toDouble())).toFloat()

    /** False when the direction is behind you or far outside the picture. */
    fun at(az: Double, alt: Double, out: FloatArray, wide: Boolean = false): Boolean {
        val a = Math.toRadians(az - shift); val p = Math.toRadians(alt + lift)
        val e = (sin(a) * cos(p)).toFloat(); val n = (cos(a) * cos(p)).toFloat(); val u = sin(p).toFloat()
        val z = -(r[2] * e + r[5] * n + r[8] * u)
        if (z < if (wide) 0.12f else 0.3f) return false
        out[0] = w / 2 + f * (r[0] * e + r[3] * n + r[6] * u) / z
        out[1] = h / 2 - f * (r[1] * e + r[4] * n + r[7] * u) / z
        return true
    }

    companion object {
        /** Focal length in screen pixels: the 4:3 camera picture fills the whole view. */
        fun focal(w: Float, h: Float, longSideFov: Float, zoom: Float): Float {
            val long = max(w, h); val short = minOf(w, h)
            return max(long, short * 4 / 3) / 2 / tan(Math.toRadians(longSideFov / 2.0)).toFloat() * zoom
        }
    }
}

/** The outlines and the colour of each. */
class Dress(val shapes: Shapes, private val hues: Map<Long, Int>) {
    val drawn = hues.keys.filter { it in shapes.lines }
    fun hue(id: Long) = hues[id] ?: 0xFFFFFFFF.toInt()
    fun of(s: Seen) = if (s.place.kind == Kind.Village) 0xFFDCE6EA.toInt() else hue(shapes.of(s.place))
}

/** Draws names, outline and the drawn land. Used on screen and for photos. */
class Painter(private val dp: Float, private val greek: Boolean, private val info: (Seen) -> String) {
    private val bold = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val name = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = 13.5f * dp; typeface = bold }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFD5DEE4.toInt(); textSize = 11f * dp }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val path = Path(); private val p = FloatArray(2)
    val tagHeight = 36 * dp
    val gap = 5 * dp
    private val lead = 22 * dp
    private val infos = HashMap<Long, String>()
    /** Where tags were drawn last: centre x, centre y, half width. Read when you tap. */
    private val hits = ArrayList<Pair<Tag, FloatArray>>()

    private fun title(s: Seen) = s.place.name(greek).let { if (it.length > 26) it.take(25).trimEnd() + "…" else it }
    private fun text(s: Seen) = infos.getOrPut(s.place.id) { info(s) }
    fun width(s: Seen) = max(name.measureText(title(s)), small.measureText(text(s))) + 22 * dp
    fun forget() { infos.clear() }

    fun tapped(x: Float, y: Float): Seen? = hits.lastOrNull { (t, c) -> kotlin.math.abs(x - c[0]) < t.width / 2 + 4 * dp && kotlin.math.abs(y - c[1]) < tagHeight / 2 + 4 * dp }?.first?.seen

    fun tags(c: Canvas, g: Lens, tags: List<Tag>, picked: Seen?, top: Float, dress: Dress? = null) {
        fun hue(s: Seen) = dress?.of(s) ?: tint(s.place.kind)
        hits.clear()
        val shown = ArrayList<Pair<Tag, FloatArray>>()
        val list = if (picked != null && tags.none { it.seen.place.id == picked.place.id }) tags + Tag(picked, width(picked), 0) else tags
        for (t in list) if (g.at(t.seen.az, t.seen.alt, p) && p[0] > -t.width && p[0] < g.w + t.width && p[1] > -g.h * 0.3f && p[1] < g.h * 1.3f) {
            val up = lead + t.step * (tagHeight + gap) + tagHeight / 2
            val y = p[1] + g.uy * up
            // Not under the bar at the top of the screen
            if (y - tagHeight / 2 < top && t.seen.place.id != picked?.place?.id) continue
            shown += t to floatArrayOf(p[0], p[1], p[0] + g.ux * up, y)
        }
        val on = picked?.place?.id
        shown.sortBy { it.first.seen.place.id == on }
        for ((t, a) in shown) {
            val sel = t.seen.place.id == on
            line.strokeWidth = 3 * dp; line.color = 0x66000000; c.drawLine(a[0], a[1], a[2], a[3], line)
            line.strokeWidth = 1.4f * dp; line.color = if (dress != null) hue(t.seen) else if (sel) PICK else 0xE6FFFFFF.toInt(); c.drawLine(a[0], a[1], a[2], a[3], line)
        }
        for ((t, a) in shown) {
            fill.color = 0x99000000.toInt(); c.drawCircle(a[0], a[1], 4.6f * dp, fill)
            fill.color = hue(t.seen); c.drawCircle(a[0], a[1], 3.4f * dp, fill)
        }
        for ((t, a) in shown) {
            val sel = t.seen.place.id == on; val hw = t.width / 2; val hh = tagHeight / 2
            c.save(); c.translate(a[2], a[3]); c.rotate(g.roll)
            fill.color = if (sel) 0xFF14303F.toInt() else 0xF0101E29.toInt()
            c.drawRoundRect(-hw, -hh, hw, hh, 7 * dp, 7 * dp, fill)
            if (sel || dress != null && t.seen.place.kind != Kind.Village) { line.color = if (sel) -1 else hue(t.seen); line.strokeWidth = (if (sel) 2.2f else 1.3f) * dp; c.drawRoundRect(-hw, -hh, hw, hh, 7 * dp, 7 * dp, line) }
            fill.color = hue(t.seen)
            glyph(c, t.seen.place.kind, -hw + 8.5f * dp, -hh + 11.5f * dp)
            c.drawText(title(t.seen), -hw + 16 * dp, -hh + 16 * dp, name)
            c.drawText(text(t.seen), -hw + 16 * dp, -hh + 30 * dp, small)
            c.restore()
            // Undo the roll for taps: close enough while the phone is held roughly level
            hits += t to floatArrayOf(a[2], a[3])
        }
    }

    private fun glyph(c: Canvas, k: Kind, x: Float, y: Float) {
        val s = 4 * dp
        when (k) {
            Kind.Peak -> { path.rewind(); path.moveTo(x - s, y + s); path.lineTo(x, y - s); path.lineTo(x + s, y + s); path.close(); c.drawPath(path, fill) }
            Kind.Island -> { c.drawArc(x - s, y - s * 0.9f, x + s, y + s * 1.1f, 180f, 180f, true, fill); c.drawRoundRect(x - s * 1.2f, y + s * 0.4f, x + s * 1.2f, y + s * 0.9f, s, s, fill) }
            Kind.Village -> c.drawRect(x - s * 0.8f, y - s * 0.8f, x + s * 0.8f, y + s * 0.8f, fill)
        }
    }

    /** The upper edge of each mountain and island in its own colour; the [chosen] one is thicker. */
    fun outlines(c: Canvas, g: Lens, dress: Dress, centre: Double, chosen: Long?) {
        val span = Math.toDegrees(kotlin.math.atan((hypot(g.w, g.h) / 2 / g.f).toDouble())) + 2; val w = Panorama.W
        val from = ((centre - span) / Panorama.STEP).toInt(); val to = ((centre + span) / Panorama.STEP).toInt()
        for (id in dress.drawn.sortedBy { it == chosen }) {
            val a = dress.shapes.lines.getValue(id); path.rewind(); var last = Float.NaN; var any = false
            for (x in from..to) {
                val v = a[Math.floorMod(x, w)]
                if (v.isNaN() || !g.at((x + 0.5) * Panorama.STEP, v.toDouble(), p)) { last = Float.NaN; continue }
                if (last.isNaN() || kotlin.math.abs(v - last) > 0.8f) path.moveTo(p[0], p[1]) else { path.lineTo(p[0], p[1]); any = true }
                last = v
            }
            if (!any) continue
            val k = if (id == chosen) 1.7f else 1f
            line.color = 0x8C000000.toInt(); line.strokeWidth = (2.8f * k + 1.8f) * dp; c.drawPath(path, line)
            line.color = dress.hue(id); line.strokeWidth = 2.8f * k * dp; c.drawPath(path, line)
        }
    }

    /** The line where the land meets the sky. */
    fun skyline(c: Canvas, g: Lens, pano: Panorama, centre: Double, strong: Boolean) {
        path.rewind(); var down = false
        val span = Math.toDegrees(kotlin.math.atan((hypot(g.w, g.h) / 2 / g.f).toDouble())) + 3
        var a = centre - span
        while (a <= centre + span) {
            if (g.at(a, pano.skyAt((a % 360 + 360) % 360).toDouble(), p)) { if (down) path.lineTo(p[0], p[1]) else path.moveTo(p[0], p[1]); down = true } else down = false
            a += Panorama.STEP
        }
        line.color = 0x80000000.toInt(); line.strokeWidth = (if (strong) 5.5f else 3.5f) * dp; c.drawPath(path, line)
        line.color = if (strong) PICK else 0xCCF6D488.toInt(); line.strokeWidth = (if (strong) 2.6f else 1.4f) * dp; c.drawPath(path, line)
    }

    private val land = Paint(Paint.FILTER_BITMAP_FLAG)
    private var landOf: Bitmap? = null
    private val sky = Paint()

    /** The drawn land and sky, for looking without the camera. */
    fun land(c: Canvas, g: Lens, pano: Bitmap, centre: Double) {
        if (landOf !== pano) { land.shader = BitmapShader(pano, Shader.TileMode.REPEAT, Shader.TileMode.CLAMP); landOf = pano }
        val far = hypot(g.w, g.h)
        if (!g.at(centre, 0.0, p, true)) { p[0] = g.w / 2; p[1] = if (g.uy < 0) g.h * 2 else -g.h }
        val hx = p[0]; val hy = p[1]; val top = g.pxPerDeg * 38
        sky.shader = LinearGradient(hx, hy, hx + g.ux * top, hy + g.uy * top, intArrayOf(0xFFDCE7EC.toInt(), 0xFFA9CBE0.toInt(), 0xFF5C97BF.toInt()), floatArrayOf(0f, 0.25f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, g.w, g.h, sky)
        val span = (Math.toDegrees(kotlin.math.atan((far / 2 / g.f).toDouble())) + 4).coerceAtMost(75.0)
        val nx = 36; val ny = 24
        val ok = BooleanArray((nx + 1) * (ny + 1)); val v = FloatArray((nx + 1) * (ny + 1) * 2); val t = FloatArray(v.size)
        for (j in 0..ny) for (i in 0..nx) {
            val az = centre - span + 2 * span * i / nx; val alt = Panorama.LOW + 0.1 + (59.8) * j / ny; val k = j * (nx + 1) + i
            ok[k] = g.at(az, alt, p, true); v[k * 2] = p[0]; v[k * 2 + 1] = p[1]
            t[k * 2] = (az / Panorama.STEP).toFloat(); t[k * 2 + 1] = Panorama.H - ((alt - Panorama.LOW) / Panorama.STEP).toFloat()
        }
        val idx = ArrayList<Short>()
        for (j in 0 until ny) for (i in 0 until nx) {
            val a = j * (nx + 1) + i; val b = a + 1; val d = a + nx + 1; val e = d + 1
            if (ok[a] && ok[b] && ok[d]) { idx += a.toShort(); idx += b.toShort(); idx += d.toShort() }
            if (ok[b] && ok[e] && ok[d]) { idx += b.toShort(); idx += e.toShort(); idx += d.toShort() }
        }
        if (idx.isNotEmpty()) c.drawVertices(Canvas.VertexMode.TRIANGLES, v.size, v, 0, t, 0, null, 0, idx.toShortArray(), 0, idx.size, land)
        // Below the drawn picture: the ground at your feet
        path.rewind(); var n = 0
        for (i in 0..nx) if (g.at(centre - span + 2 * span * i / nx, Panorama.LOW + 0.3, p, true)) { if (n++ == 0) path.moveTo(p[0], p[1]) else path.lineTo(p[0], p[1]) }
        if (n > 1) {
            path.lineTo(p[0] - g.ux * far * 2, p[1] - g.uy * far * 2); path.lineTo(g.w / 2 - g.ux * far * 3, g.h / 2 - g.uy * far * 3)
            g.at(centre - span, Panorama.LOW + 0.3, p, true); path.lineTo(p[0] - g.ux * far * 2, p[1] - g.uy * far * 2); path.close()
            fill.color = 0xFF5F6E3E.toInt(); c.drawPath(path, fill)
        }
    }

    companion object {
        const val PICK = 0xFFFFC94D.toInt()
        fun tint(k: Kind) = when (k) { Kind.Peak -> 0xFFF2A33A.toInt(); Kind.Island -> 0xFF5CC8E8.toInt(); Kind.Village -> 0xFFB6DB8A.toInt() }
    }
}
