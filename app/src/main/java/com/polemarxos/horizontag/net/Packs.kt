package com.polemarxos.horizontag.net

import com.polemarxos.horizontag.core.Atlas
import com.polemarxos.horizontag.core.Volume
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/** A country you can download. [core] are the tiles that hold its towns, [tiles] also the ones around it. */
class Pack(val id: String, val version: String, val size: Long, val sha256: String, val places: Int, val core: Set<Int>, val tiles: Set<Int>, private val el: String?, private val en: String?, val raw: String) {
    fun name(greek: Boolean): String = (if (greek) el else en) ?: java.util.Locale.Builder().setRegion(id).build().getDisplayCountry(java.util.Locale.forLanguageTag(if (greek) "el" else "en"))

    companion object {
        private val ID = Regex("[A-Z]{2}")
        fun of(o: JSONObject): Pack {
            fun keys(n: String) = o.getJSONArray(n).let { a -> (0 until a.length()).map { i -> a.getJSONArray(i).let { Atlas.key(it.getInt(0), it.getInt(1)) } }.toSet() }
            val id = o.getString("id"); require(ID.matches(id))
            return Pack(id, o.getString("version"), o.getLong("size"), o.getString("sha256"), o.optInt("places"), keys("core"), keys("tiles"), o.optString("el").ifEmpty { null }, o.optString("en").ifEmpty { null }, o.toString())
        }
        fun list(json: String): List<Pack> = JSONObject(json).getJSONArray("packs").let { a -> (0 until a.length()).map { of(a.getJSONObject(it)) } }
    }
}

/** Countries on the phone: each in its own folder, with info.json next to its tiles. */
class Shelf(private val dir: File) {
    fun installed(): List<Pack> = dir.listFiles().orEmpty().filter { it.isDirectory && !it.name.endsWith(TMP) }.mapNotNull { d -> runCatching { Pack.of(JSONObject(File(d, "info.json").readText())) }.getOrNull() }.sortedBy { it.id }
    fun volume(p: Pack) = Volume(p.id, p.tiles) { n -> File(File(dir, p.id), n).takeIf { it.exists() }?.inputStream() }
    fun remove(id: String) { File(dir, id).deleteRecursively() }

    /** Downloads, checks and unpacks a country. The old copy stays until the new one is complete. */
    fun install(p: Pack, url: String = "$HOME${p.id}.zip", step: (Float) -> Unit) {
        val tmp = File(dir, p.id + TMP).apply { deleteRecursively(); mkdirs() }
        try {
            if (tmp.usableSpace < p.size * 3) throw NoRoom()
            val zip = File(tmp, "pack.zip"); val md = MessageDigest.getInstance("SHA-256")
            Web.get(url) { input, _ ->
                zip.outputStream().use { out ->
                    val b = ByteArray(65536); var done = 0L
                    while (true) { val n = input.read(b); if (n < 0) break; out.write(b, 0, n); md.update(b, 0, n); done += n; step((done.toFloat() / p.size).coerceAtMost(1f) * 0.95f) }
                }
            }
            if (md.digest().joinToString("") { "%02x".format(it) } != p.sha256) throw IOException("The download is damaged")
            ZipInputStream(zip.inputStream().buffered()).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break
                    if (!FILE.matches(e.name)) throw IOException("Unknown file in the download")
                    File(tmp, e.name).apply { parentFile!!.mkdirs() }.outputStream().use { z.copyTo(it) }
                }
            }
            zip.delete(); File(tmp, "info.json").writeText(p.raw)
            val to = File(dir, p.id); to.deleteRecursively()
            if (!tmp.renameTo(to)) throw IOException("The files could not be stored")
            step(1f)
        } finally { tmp.deleteRecursively() }
    }

    class NoRoom : IOException()

    companion object {
        const val HOME = "https://raw.githubusercontent.com/polemarxos/Android-HorizonTag/packs/"
        private const val TMP = ".new"
        private val FILE = Regex("top\\.bin|(dem|places)/-?\\d{1,3}_-?\\d{1,3}\\.bin")
    }
}
