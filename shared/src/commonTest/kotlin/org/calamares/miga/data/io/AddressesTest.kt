package org.calamares.miga.data.io

import kotlin.test.Test
import kotlin.test.assertEquals

class AddressesTest {
    @Test
    fun `values are encoded for an address`() {
        assertEquals("pan%20con%20tomate", urlEncode("pan con tomate"))
        assertEquals("a%2Fb%3Fc%26d%3D1%2B1", urlEncode("a/b?c&d=1+1"))
        assertEquals("%C3%B1oquis-_.*", urlEncode("ñoquis-_.*"))
        assertEquals("ñoquis, 100% a/b", urlDecode(urlEncode("ñoquis, 100% a/b")))
        assertEquals("100% pan", urlDecode("100% pan"))
    }

    @Test
    fun `addresses are resolved from the file that has them`() {
        val base = "https://example.org/packs/es/catalog.json?v=2"
        assertEquals("https://example.org/packs/es/a.zip", resolveAgainst(base, "a.zip"))
        assertEquals("https://example.org/packs/a.zip?x=1", resolveAgainst(base, "../a.zip?x=1"))
        assertEquals("https://example.org/packs/es/a/b.jpg", resolveAgainst(base, "./a/b.jpg"))
        assertEquals("https://example.org/a.zip", resolveAgainst(base, "/a.zip"))
        assertEquals("https://cdn.example.com/a.zip", resolveAgainst(base, "//cdn.example.com/a.zip"))
        assertEquals("http://other.example/a.zip", resolveAgainst(base, "http://other.example/a.zip"))
        assertEquals("https://example.org/a.zip", resolveAgainst("https://example.org", "a.zip"))
    }
}
