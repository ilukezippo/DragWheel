package io.github.ilukezippo.dragwheel

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.net.HttpURLConnection
import java.net.URL

/** A website's icon: the biggest one its home page lists (apple-touch-icon, icon), else /favicon.ico. */
object Favicon {
    private const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

    fun get(link: String): Bitmap? {
        val u = runCatching { URL(link) }.getOrNull() ?: return null
        val home = URL(u.protocol, u.host, "/")
        val html = runCatching { open(home).inputStream.use { it.readNBytes2(600_000) }.toString(Charsets.UTF_8) }.getOrNull() ?: ""
        val candidates = mutableListOf<Pair<Int, String>>()           // size, link
        Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE).findAll(html).forEach { m ->
            val tag = m.value
            val rel = attr(tag, "rel")?.lowercase() ?: return@forEach
            if (!rel.contains("icon")) return@forEach
            val href = attr(tag, "href") ?: return@forEach
            if (href.endsWith(".svg", true)) return@forEach              // Android can't draw these here
            val size = attr(tag, "sizes")?.substringBefore('x')?.toIntOrNull()
                ?: if (rel.contains("apple-touch")) 180 else 32
            candidates += size to href.replace("&amp;", "&")
        }
        candidates += 16 to "/favicon.ico"
        for ((_, href) in candidates.sortedByDescending { it.first }) {
            val b = runCatching { open(URL(home, href)).inputStream.use { BitmapFactory.decodeStream(it) } }.getOrNull()
            if (b != null && b.width >= 16) return b
        }
        return null
    }

    private fun attr(tag: String, name: String) =
        Regex("\\b$name\\s*=\\s*(\"([^\"]*)\"|'([^']*)'|([^\\s>]+))", RegexOption.IGNORE_CASE).find(tag)
            ?.let { it.groupValues[2].ifEmpty { it.groupValues[3] }.ifEmpty { it.groupValues[4] } }

    private fun open(u: URL) = (u.openConnection() as HttpURLConnection).apply {
        connectTimeout = 7000; readTimeout = 7000; instanceFollowRedirects = true
        setRequestProperty("User-Agent", UA)
    }

    private fun java.io.InputStream.readNBytes2(max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(16384)
        while (out.size() < max) { val n = read(buf); if (n < 0) break; out.write(buf, 0, n) }
        return out.toByteArray()
    }
}
