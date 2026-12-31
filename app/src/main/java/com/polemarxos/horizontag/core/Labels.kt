package com.polemarxos.horizontag.core

/** A name tag and how many steps above its place it hangs, so that tags do not cover each other. */
class Tag(val seen: Seen, val width: Float, val step: Int)

object Labels {
    /** Places tags once for the whole circle, so they stay put while you turn. Better known places go first. */
    fun arrange(items: List<Seen>, pxPerDeg: Float, height: Float, gap: Float, steps: Int, width: (Seen) -> Float): List<Tag> {
        class Box(val x: Float, val half: Float, val y: Float)
        val round = 360 * pxPerDeg
        val cells = HashMap<Int, MutableList<Box>>(); val cell = 220f
        val n = (round / cell).toInt().coerceAtLeast(1)
        fun cellsOf(x: Float, half: Float) = (kotlin.math.floor((x - half) / cell).toInt()..kotlin.math.floor((x + half) / cell).toInt()).map { Math.floorMod(it, n) }.distinct()
        val out = ArrayList<Tag>()
        for (s in items) {
            val w = width(s); val x = s.az.toFloat() * pxPerDeg; val half = w / 2 + gap; val cs = cellsOf(x, half)
            val base = -s.alt.toFloat() * pxPerDeg
            val free = (0 until steps).firstOrNull { k ->
                val y = base - k * (height + gap)
                cs.none { c -> cells[c].orEmpty().any { o ->
                    var dx = kotlin.math.abs(o.x - x); if (dx > round / 2) dx = round - dx
                    dx < o.half + half - gap && kotlin.math.abs(o.y - y) < height + gap * 0.99f
                } }
            } ?: continue
            val box = Box(x, half, base - free * (height + gap))
            for (c in cs) cells.getOrPut(c) { ArrayList() } += box
            out += Tag(s, w, free)
        }
        return out
    }
}
