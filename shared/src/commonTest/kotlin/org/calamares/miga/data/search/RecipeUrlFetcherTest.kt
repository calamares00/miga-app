package org.calamares.miga.data.search

import kotlin.test.assertEquals
import kotlin.test.Test

class RecipeUrlFetcherTest {

    @Test
    fun `tags scripts and styles are removed and entities decoded`() {
        val html = """<html><head><style>p{color:red}</style><script>var a = "<b>";</script></head>
            <body><h1>Tortilla de patatas</h1><!-- ad --><p>4 huevos &amp; 2 patatas, 1&frac12; cebolla, a&ntilde;ade sal &#8211; &#xF3;k</p></body></html>"""
        assertEquals(
            "Tortilla de patatas\n4 huevos & 2 patatas, 1½ cebolla, añade sal – ók",
            RecipeUrlFetcher.extractReadableText(html)
        )
    }

    @Test
    fun `each block of the page is a line whatever the line breaks of its source`() {
        val html = "<ul><li>200 g de\n   <b>harina</b></li>\n<li>1 huevo</li></ul><p>Asa el cochinillo.</p>\n\n<p>Sube a 220&nbsp;°C<br>y dora 10 minutos.</p>"
        assertEquals("200 g de harina\n1 huevo\nAsa el cochinillo.\nSube a 220 °C\ny dora 10 minutos.", RecipeUrlFetcher.extractReadableText(html))
    }

    @Test
    fun `unknown entities are left untouched`() {
        assertEquals("a &foo; b", RecipeUrlFetcher.extractReadableText("a &foo; b"))
    }

    @Test
    fun `charset comes from the header then the meta tag then defaults to utf-8`() {
        val latin = byteArrayOf('n'.code.toByte(), 0xE1.toByte())
        val meta = "<meta charset=\"ISO-8859-1\">".encodeToByteArray()
        assertEquals("ná", RecipeUrlFetcher.textOf("text/html; charset=iso-8859-1", latin))
        assertEquals("ná", RecipeUrlFetcher.textOf("text/html", meta + latin).substringAfter('>'))
        assertEquals("<p>piña</p>", RecipeUrlFetcher.textOf(null, "<p>piña</p>".encodeToByteArray()))
        assertEquals("piña", RecipeUrlFetcher.textOf("text/html; charset=bogus-charset", "piña".encodeToByteArray()))
    }

    @Test
    fun `numbered entities give their character`() {
        assertEquals("½ taza 🍅 &#9999999;", RecipeUrlFetcher.decodeEntities("&#189; taza &#x1F345; &#9999999;"))
    }
}
