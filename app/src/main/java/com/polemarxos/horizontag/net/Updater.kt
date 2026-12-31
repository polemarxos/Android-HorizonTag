package com.polemarxos.horizontag.net

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.polemarxos.horizontag.BuildConfig
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** New versions of the app from its GitHub releases. The download must have the same signature as the installed app. */
object Updater {
    private const val LATEST = "https://api.github.com/repos/polemarxos/Android-HorizonTag/releases/latest"
    const val FILE = "HorizonTag.apk"

    class Update(val version: String, val notes: String, val url: String, val size: Long, val sha256: String?)

    /** The newer version, or null. */
    fun check(): Update? = try { parse(Web.text(LATEST, "application/vnd.github+json"))?.takeIf { newer(it.version, BuildConfig.VERSION_NAME) } } catch (e: Web.Status) { if (e.code == 404) null else throw e }

    fun parse(json: String): Update? {
        val o = JSONObject(json); val a = o.optJSONArray("assets") ?: return null
        val f = (0 until a.length()).map { a.getJSONObject(it) }.firstOrNull { it.optString("name") == FILE } ?: return null
        return Update(o.getString("tag_name").removePrefix("v"), o.optString("body").substringBefore("\n### ").replace(Regex("(?m)^#+ .*\\n?"), "").trim(), f.getString("browser_download_url"), f.optLong("size"),
            f.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:"))
    }

    fun newer(a: String, b: String): Boolean {
        fun p(v: String) = v.split('.').map { it.toIntOrNull() ?: 0 }
        val x = p(a); val y = p(b)
        for (i in 0 until maxOf(x.size, y.size)) { val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }; if (d != 0) return d > 0 }
        return false
    }

    fun download(ctx: Context, u: Update, step: (Float) -> Unit): File {
        val dir = File(ctx.cacheDir, "updates").apply { deleteRecursively(); mkdirs() }
        val f = File(dir, FILE); val md = MessageDigest.getInstance("SHA-256")
        Web.get(u.url, "application/octet-stream") { s, n ->
            val all = (if (n > 0) n else u.size).coerceAtLeast(1)
            f.outputStream().use { o -> val b = ByteArray(65536); var done = 0L; while (true) { val r = s.read(b); if (r < 0) break; o.write(b, 0, r); md.update(b, 0, r); done += r; step((done.toFloat() / all).coerceAtMost(1f)) } }
        }
        val sum = md.digest().joinToString("") { "%02x".format(it) }
        if (u.size > 0 && f.length() != u.size || u.sha256 != null && u.sha256 != sum) { f.delete(); throw IOException("The download is damaged") }
        val pm = ctx.packageManager
        val new = pm.getPackageArchiveInfo(f.path, PackageManager.GET_SIGNING_CERTIFICATES)
        val own = pm.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val a = new?.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet(); val b = own.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet()
        if (new?.packageName != ctx.packageName || a.isNullOrEmpty() || a != b) { f.delete(); throw IOException("The download is not a genuine HorizonTag") }
        return f
    }

    fun mayInstall(ctx: Context) = ctx.packageManager.canRequestPackageInstalls()
    fun askPermission(ctx: Context) = ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    fun install(ctx: Context, f: File) = ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f), "application/vnd.android.package-archive")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
}
