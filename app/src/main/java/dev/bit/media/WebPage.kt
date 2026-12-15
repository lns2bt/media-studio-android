package dev.bit.media

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.nio.charset.Charset

// Keep edits with the source across rotations and tab switches, outside the activity state bundle.
internal class TextDraft(var value: String? = null)

internal data class WebImage(val url: String, val label: String)
internal data class WebPage(
    val title: String, val images: List<WebImage>, val text: String = "", val article: String = "",
) {
    val pageDraft = TextDraft()
    val articleDraft = TextDraft()
}

internal object WebReader {
    private const val PAGE_LIMIT = 3 * 1024 * 1024
    private const val IMAGE_LIMIT = 64 * 1024 * 1024

    private fun allowed(value: String) = runCatching {
        val uri = URI(value)
        value.length <= 8192 && uri.scheme.equals("https", true) &&
            !uri.host.isNullOrBlank() && uri.userInfo == null
    }.getOrDefault(false)

    /** Extract markup only. Never load scripts, stylesheets or candidate images during discovery. */
    fun parse(bytes: ByteArray, url: String, charset: String? = null): WebPage {
        val doc = Jsoup.parse(bytes.inputStream(), charset, url)
        val images = linkedMapOf<String, WebImage>()
        fun add(src: String, label: String) {
            if (src.isBlank() || src.length > 8192 || images.size >= 200) return
            val link = runCatching { URI(doc.baseUri()).resolve(src.trim()).toASCIIString().substringBefore('#') }
                .getOrNull() ?: return
            if (allowed(link)) images.putIfAbsent(link, WebImage(link, label.trim().take(100)))
        }
        for (node in doc.select("meta[property=og:image], meta[name=twitter:image], img, picture source")) {
            if (images.size >= 200) break
            if (node.tagName() == "meta") add(node.attr("content"), "Cover")
            else {
                val label = node.attr("alt")
                for (key in listOf("data-src", "data-original", "src")) add(node.attr(key), label)
                for (key in listOf("srcset", "data-srcset")) {
                    val set = node.attr(key)
                    if (set.startsWith("data:", ignoreCase = true)) continue
                    for (candidate in set.splitToSequence(',')) {
                        val part = candidate.trim()
                        add(part.substringBefore(' '), listOf(label, part.substringAfter(' ', "")).joinToString(" "))
                        if (images.size >= 200) break
                    }
                }
            }
        }
        doc.select("script,style,noscript,template,svg,iframe,[hidden],[aria-hidden=true]").remove()
        fun content(root: Element): String = root.wholeText().lineSequence()
            .map { it.trim() }.filter { it.isNotBlank() }.joinToString("\n")
        // Retain paragraph boundaries even on minified sites.
        doc.select("p,li,h1,h2,h3,h4,h5,h6,div,section,tr,blockquote,article,main,header,footer,nav").forEach { it.appendText("\n") }
        val text = content(doc.body())
        val main = doc.selectFirst("article") ?: doc.selectFirst("main, [role=main]")
        return WebPage(doc.title().ifBlank { URI(url).host }.take(160), images.values.toList(), text,
            main?.let(::content).orEmpty().takeUnless { it == text }.orEmpty())
    }

    private fun <T> read(link: String, block: (HttpURLConnection) -> T): T {
        require(allowed(link)) { "Use an HTTPS link without embedded credentials." }
        val connection = URL(link).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 10000
            connection.readTimeout = 15000
            connection.setRequestProperty("User-Agent", "MediaStudio/0.6 (Android)")
            val code = connection.responseCode
            require(code in 200..299) { "HTTP Error $code" }
            require(allowed(connection.url.toString())) { "Unsupported redirect." }
            return block(connection)
        } finally { connection.disconnect() }
    }

    private fun transfer(connection: HttpURLConnection, output: OutputStream, limit: Int,
                         tick: (Long, Long) -> Unit) {
        val total = connection.contentLengthLong
        val error = "File exceeds the ${limit / 1024 / 1024} MB limit."
        require(total <= limit) { error }
        val buf = ByteArray(64 * 1024)
        var copied = 0L
        connection.inputStream.use { input ->
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                copied += n
                require(copied <= limit) { error }
                tick(copied, total)
                output.write(buf, 0, n)
            }
        }
        require(copied > 0 && (total < 0 || total == copied)) { "Incomplete response. Try again." }
    }

    fun inspect(link: String): WebPage = read(link) { connection ->
        val url = connection.url
        val type = connection.contentType.orEmpty().substringBefore(';').trim().lowercase()
        val title = url.path.substringAfterLast('/').substringBeforeLast('.').ifBlank { url.host }.take(120)
        if (type.startsWith("image/")) return@read WebPage(title, listOf(WebImage(url.toString(), title)))
        require(type in listOf("text/html", "application/xhtml+xml", "text/plain", "")) {
            "Expected a web page, plain text or an image. Try Audio & video for media links."
        }
        val bytes = ByteArrayOutputStream().use { out ->
            transfer(connection, out, PAGE_LIMIT) { _, _ ->
                if (Thread.currentThread().isInterrupted) throw InterruptedException()
            }
            out.toByteArray()
        }
        val charset = Regex("""(?i)charset=["']?([a-z0-9._-]+)""").find(connection.contentType.orEmpty())
            ?.groupValues?.get(1)?.let { runCatching { Charset.forName(it) }.getOrNull() }
        if (type == "text/plain") WebPage(title, emptyList(), bytes.toString(charset ?: Charsets.UTF_8))
        else parse(bytes, url.toString(), charset?.name())
    }

    fun download(url: String, output: OutputStream, tick: (Long, Long) -> Unit) = read(url) {
        transfer(it, output, IMAGE_LIMIT, tick)
    }
}
