package com.polemarxos.horizontag.core

import java.io.InputStream
import kotlin.math.cos
import kotlin.math.floor

/** One set of map data: the one inside the app or a downloaded country. [tiles] are keys made by [Atlas.key]. */
class Volume(val id: String, val tiles: Set<Int>, val open: (String) -> InputStream?)

/** All names and terrain on the phone, in tiles of 1° × 1°. */
class Atlas(private val base: Volume, volumes: List<Volume>) {
    private val owner = HashMap<Int, Volume>()
    init { for (v in listOf(base) + volumes) for (t in v.tiles) owner.putIfAbsent(t, v) }
    private val tops: List<Place>
    private val loaded = HashMap<Int, List<Place>>()
    val land = Terrain { name -> tileOf(name)?.let { owner[it] }?.open?.invoke(name) }

    init {
        // Everything of the app's own data, and the best known places of the downloaded countries
        for (t in base.tiles) tile(t)
        tops = volumes.flatMap { v -> v.open("top.bin")?.let(Places::read)?.let(Places::oneName).orEmpty().filter { owner[(it.id / 1_000_000).toInt()] === v } }
    }

    private fun tileOf(name: String): Int? {
        val m = NAME.matchEntire(name) ?: return null
        return key(m.groupValues[1].toInt(), m.groupValues[2].toInt())
    }

    private fun tile(k: Int): List<Place> = loaded.getOrPut(k) { owner[k]?.open?.invoke("places/${k / 1000}_${k % 1000 - 500}.bin")?.let(Places::read)?.let(Places::oneName).orEmpty() }

    fun covers(s: Spot) = keyAt(s) in owner

    /** The places that could be in sight from here. */
    @Synchronized
    fun near(at: Spot, km: Int): List<Place> {
        val dy = km / 111.0 + 0.3; val dx = dy / cos(Math.toRadians(at.lat)).coerceAtLeast(0.2)
        val keys = HashSet<Int>()
        for (la in floor(at.lat - dy).toInt()..floor(at.lat + dy).toInt()) for (lo in floor(at.lon - dx).toInt()..floor(at.lon + dx).toInt()) key(la, lo).let { if (it in owner) keys += it }
        loaded.keys.retainAll { it in keys || it in base.tiles }
        // A big island counts by its highest point, which can be farther away than its coast
        return keys.flatMap(::tile) + (tops.asSequence() + base.tiles.asSequence().filter { it !in keys }.flatMap { tile(it).asSequence() })
            .filter { it.kind == Kind.Island && it.weight > 400 && (it.id / 1_000_000).toInt() !in keys }
    }

    /** For the search: all that is loaded and the best known places of the rest. */
    @Synchronized
    fun known(): List<Place> = loaded.values.flatten() + tops.filter { (it.id / 1_000_000).toInt() !in loaded }

    companion object {
        private val NAME = Regex("(?:dem|places)/(-?\\d+)_(-?\\d+)\\.bin")
        fun key(la: Int, lo: Int) = la * 1000 + lo + 500
        fun keyAt(s: Spot) = key(floor(s.lat).toInt(), floor(s.lon).toInt())
        /** Greece with the land around it, and Cyprus with the coast it sees. */
        val BASE: Set<Int> = buildSet { for (la in 34..41) for (lo in 19..29) add(key(la, lo)); for (la in 34..37) for (lo in 32..34) add(key(la, lo)) }
    }
}
