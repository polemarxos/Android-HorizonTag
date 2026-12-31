package com.polemarxos.horizontag.core

import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.InflaterInputStream
import kotlin.math.floor

/** Heights of the land, in 1°×1° tiles with a point every 6 arc seconds (about 185 × 145 m). No tile = sea. */
class Terrain(private val open: (String) -> InputStream?) {
    private val tiles = ConcurrentHashMap<Int, ShortArray>()
    private val none = ShortArray(0)

    private fun tile(la: Int, lo: Int): ShortArray = tiles.getOrPut(la * 1000 + lo + 500) {
        (try { open("dem/${la}_$lo.bin") } catch (_: java.io.IOException) { null })?.use { decode(it) } ?: none
    }

    private fun decode(raw: InputStream): ShortArray {
        val n = N * N
        val b = ByteArray(n * 2); val s = InflaterInputStream(raw, java.util.zip.Inflater(), 65536)
        var p = 0
        while (p < b.size) { val r = s.read(b, p, b.size - p); if (r < 0) error("short terrain tile"); p += r }
        val d = IntArray(n); val t = ShortArray(n)
        for (r in 0 until N) for (c in 0 until N) {
            val i = r * N + c
            val z = ((b[i].toInt() and 255) shl 8) or (b[n + i].toInt() and 255)
            var v = (z ushr 1) xor -(z and 1)
            if (r > 0 && c > 0) v += d[i - N]
            d[i] = v
            t[i] = (v + when { c > 0 -> t[i - 1].toInt(); r > 0 -> t[i - N].toInt(); else -> 0 }).toShort()
        }
        return t
    }

    fun height(lat: Double, lon: Double): Float {
        val la = floor(lat).toInt(); val lo = floor(lon).toInt()
        val t = tile(la, lo)
        if (t.isEmpty()) return 0f
        val y = ((la + 1 - lat) * (N - 1)).toFloat(); val x = ((lon - lo) * (N - 1)).toFloat()
        val r = y.toInt().coerceIn(0, N - 2); val c = x.toInt().coerceIn(0, N - 2); val fy = y - r; val fx = x - c
        val i = r * N + c
        return (t[i] * (1 - fx) + t[i + 1] * fx) * (1 - fy) + (t[i + N] * (1 - fx) + t[i + N + 1] * fx) * fy
    }

    fun forget() = tiles.clear()

    /** Forget tiles far from here. */
    fun trim(at: Spot, km: Int) {
        val d = km / 85 + 2; val w = d / kotlin.math.cos(Math.toRadians(at.lat)).coerceAtLeast(0.2)
        tiles.keys.removeAll { k -> kotlin.math.abs(k / 1000 - at.lat) > d || kotlin.math.abs(k % 1000 - 500 - at.lon) > w }
    }

    companion object { const val N = 601 }
}
