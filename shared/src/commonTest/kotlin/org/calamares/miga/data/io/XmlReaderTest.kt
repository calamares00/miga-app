package org.calamares.miga.data.io

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class XmlReaderTest {
    @Test
    fun `reads elements with their namespace and attributes and text`() {
        val root = assertNotNull(
            XmlReader.parse(
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE rss [ <!ENTITY x "y"> ]>
                <!-- a > comment -->
                <rss xmlns:m="http://media" xmlns="http://plain">
                  <item a='1 &amp; 2' b = "x"><title>Pan &#8211; &#x1F35E; &lt;b&gt;</title><m:thumbnail url="t.jpg"/></item>
                  <item xmlns="http://other"><title><![CDATA[<p>Sopa & pan</p>]]></title></item>
                </rss>
                """.trimIndent()
            )
        )
        assertEquals("rss", root.name)
        val (first, second) = root.descendants("item")
        assertEquals("1 & 2", first.attribute("a"))
        assertEquals("x", first.attribute("b"))
        assertEquals("", first.attribute("c"))
        assertEquals("Pan – 🍞 <b>", first.child("title")?.text)
        assertEquals("http://media", first.child("thumbnail")?.namespace)
        assertEquals("<p>Sopa & pan</p>", second.text)
        assertEquals("http://other", second.child("title")?.namespace)
        assertEquals(1, root.descendants("item", "http://plain").size)
        assertEquals(listOf("title", "title"), root.descendants("title").map { it.name })
    }

    @Test
    fun `badly written documents give nothing`() {
        listOf(
            "", "hello", "<a>", "<a></b>", "<a/><b/>", "<a>&nbsp;</a>", "<a>fish & chips</a>", "<a b></a>", "<a b=1/>", "<a b='1' b='2'/>",
            "<x:a/>", "<a", "<a b='", "</a>", "<a><![CDATA[x</a>", "<a/>text", "<a>&#xD800000;</a>", "<", "<a/", "<a b='<'/>"
        ).forEach { assertNull(XmlReader.parse(it), it) }
    }
}
