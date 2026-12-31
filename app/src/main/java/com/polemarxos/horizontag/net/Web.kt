package com.polemarxos.horizontag.net

import com.polemarxos.horizontag.BuildConfig
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

object Web {
    class Status(val code: Int) : IOException("HTTP $code")

    fun <T> get(url: String, accept: String = "*/*", read: (InputStream, Long) -> T): T {
        var at = url
        for (i in 0..5) {
            require(at.startsWith("https://"))
            val c = URL(at).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 15_000; c.readTimeout = 30_000; c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", "HorizonTag/${BuildConfig.VERSION_NAME}"); c.setRequestProperty("Accept", accept)
                val code = c.responseCode
                if (code in 300..399) { at = c.getHeaderField("Location") ?: throw Status(code); continue }
                if (code != 200) throw Status(code)
                return c.inputStream.use { read(it, c.contentLengthLong) }
            } finally { c.disconnect() }
        }
        throw IOException("Too many redirects")
    }
    fun text(url: String, accept: String = "*/*") = get(url, accept) { s, _ -> s.readBytes().decodeToString() }
}
