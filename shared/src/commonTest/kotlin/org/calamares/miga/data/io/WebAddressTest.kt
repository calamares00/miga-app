package org.calamares.miga.data.io

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WebAddressTest {

    private fun parts(text: String) = WebAddress.of(text)?.let { listOf(it.scheme, it.host, it.path, it.query) }

    @Test
    fun `an address is split in its parts`() {
        assertEquals(listOf("https", "www.Example.org", "/recetas/pan", "id=1&b=a%20b"), parts("HTTPS://www.Example.org:8443/recetas/pan?id=1&b=a%20b#pasos"))
        assertEquals(listOf("https", "example.org", "", null), parts("https://user:pass@example.org"))
        assertEquals(listOf("", null, "/recetas/pan", null), parts("/recetas/pan"))
        assertEquals(listOf("https", "example.org", "/a", null), parts("https://example.org/a#b?c"))
    }

    @Test
    fun `the path is decoded`() {
        assertEquals("/jamón y piña", WebAddress.of("https://example.org/jam%C3%B3n%20y%20pi%C3%B1a")?.path)
        assertEquals("/jamón", WebAddress.of("https://example.org/jamón")?.path)
    }

    @Test
    fun `what is not an address gives null`() {
        assertNull(WebAddress.of("https://example.org/a b"))
        assertNull(WebAddress.of("pan <b>"))
        assertNull(WebAddress.of("https://example.org/100%"))
    }
}
