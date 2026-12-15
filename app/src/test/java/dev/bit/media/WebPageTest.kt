package dev.bit.media

import org.junit.Assert.*
import org.junit.Test

class WebPageTest {
    private fun read(html: String) = WebReader.parse(html.toByteArray(), "https://example.org/news/item")

    @Test fun resolvesLazyImagesAndResponsiveVariants() {
        val page = read("""
            <title>News &amp; Photos</title><meta property="og:image" content="/cover.jpg">
            <img src="../cover.jpg#duplicate"><picture>
            <source srcset="//cdn.example.org/1.jpg 1x, /large.webp 2x">
            <img data-src="photo.jpg" src="data:image/gif;base64,abc" alt="Photo"></picture>
        """)
        assertEquals("News & Photos", page.title)
        assertEquals(listOf("https://example.org/cover.jpg", "https://cdn.example.org/1.jpg",
            "https://example.org/large.webp", "https://example.org/news/photo.jpg"), page.images.map { it.url })
        assertEquals("Photo", page.images.last().label)
    }

    @Test fun articleAndPageTextExcludeScriptsAndHiddenContent() {
        val page = read("""<nav>Menu</nav><article><h1>Hi</h1><p>One &amp; two</p><p>Österreich</p>
            <script>code()</script><div hidden>Hidden</div></article><footer>End</footer>""")
        assertEquals("Hi\nOne & two\nÖsterreich", page.article)
        assertFalse(page.text.contains("code()"))
        assertFalse(page.text.contains("Hidden"))
        assertTrue(page.text.contains("Menu"))
    }

    @Test fun skipsNonWebAndInsecureSourcesAndBoundsResults() {
        val invalid = """<img src="file:///abc"><img src="javascript:foo"><img src="http://example.org/a">
            <img src="https://user:pass@example.org/a">"""
        assertTrue(read(invalid).images.isEmpty())
        assertEquals(200, read((1..225).joinToString("") { "<img src='/$it.png'>" }).images.size)
    }
}
