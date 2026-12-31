package com.polemarxos.horizontag.core

import java.io.DataInputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream

enum class Kind { Peak, Island, Village }

/** High points of an island or of a big mountain, and the coast of an island (no points for a mountain). */
class Coast(val area: Float, val tops: List<Pair<Spot, Int>>, val la: DoubleArray, val lo: DoubleArray)

class Place(
    val id: Long, val kind: Kind, val spot: Spot, val height: Int, /** The height comes from the terrain, not from a survey. */ val approx: Boolean,
    /** Two letters, as GR or IT. */ val country: String, val weight: Float,
    val el: String, val en: String, val subEl: String, val subEn: String, val coast: Coast?,
) {
    fun name(greek: Boolean) = if (greek) el else en
    /** A mountain, and not one of the lower summits of a mountain. Known from how much it stands out. */
    var main = standsOut()
    private fun standsOut(): Boolean {
        if (kind != Kind.Peak) return false
        val out = weight - 0.15f * height
        return coast != null || out >= 100 && out >= 0.35f * height || out >= 250 && country != "GR" && country != "CY"
    }
    fun sub(greek: Boolean) = if (greek) subEl else subEn
    /** Both languages without accents, for the search. */
    val key: String by lazy { plain("$el $en $subEl $subEn") }
}

fun plain(s: String): String = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase().replace('ς', 'σ')

object Places {
    /** Summits side by side are one mountain: only the best known keeps its name. */
    fun oneName(l: List<Place>): List<Place> {
        val kept = ArrayList<Place>()
        for (p in l.filter { it.main }.sortedByDescending { it.weight }) if (kept.any { Geo.distance(it.spot, p.spot) < 1600 }) p.main = false else kept += p
        return l
    }

    fun read(raw: InputStream): List<Place> = DataInputStream(GZIPInputStream(raw, 65536).buffered(65536)).use { s ->
        fun spot() = Spot(s.readInt() / 1e5, s.readInt() / 1e5)
        List(s.readInt()) {
            val id = s.readLong()
            val kind = Kind.entries[s.readByte().toInt()]
            val at = spot(); val h = s.readShort().toInt(); val approx = s.readByte().toInt() == 1; val co = "" + s.readByte().toInt().toChar() + s.readByte().toInt().toChar(); val w = s.readFloat()
            val el = s.readUTF(); val en = s.readUTF().ifEmpty { el }; val se = s.readUTF(); val sn = s.readUTF().ifEmpty { se }
            val coast = if (kind == Kind.Village || kind == Kind.Peak && s.readByte().toInt() == 0) null else {
                val area = s.readFloat()
                val tops = List(s.readUnsignedShort()) { spot() to s.readShort().toInt() }
                val n = s.readUnsignedShort(); val la = DoubleArray(n); val lo = DoubleArray(n)
                for (i in 0 until n) { la[i] = s.readInt() / 1e5; lo[i] = s.readInt() / 1e5 }
                Coast(area, tops, la, lo)
            }
            Place(id, kind, at, h, approx, co, w, el, en, se, sn, coast)
        }
    }
}
