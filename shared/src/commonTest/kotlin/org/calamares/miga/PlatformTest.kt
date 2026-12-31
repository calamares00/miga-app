package org.calamares.miga

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Both systems have to give the same answers: recipes and their fingerprints travel between phones. */
class PlatformTest {
    @Test
    fun `accents come apart from their letters`() {
        assertEquals("n\u0303a\u0301", "ñá".decomposed())
        assertEquals("pan", "pan".decomposed())
    }

    @Test
    fun `hashes are the standard ones`() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", sha256Hex("abc".encodeToByteArray()))
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", sha256Hex(ByteArray(0)))
    }

    @Test
    fun `countries have a name in each language`() {
        assertTrue(countryCodes().containsAll(listOf("ES", "MX", "JP", "GB")))
        assertEquals("Japón", countryDisplayName("JP", "es"))
        assertEquals("Japan", countryDisplayName("JP", "en"))
    }

    @Test
    fun `the cache computes each value once`() {
        val cache = SharedCache<String, Int>()
        var computed = 0
        repeat(2) { assertEquals(7, cache.getOrPut("a") { computed++; 7 }) }
        assertEquals(1, computed)
        cache.clear()
        assertNull(cache["a"])
        assertEquals(0, cache.size)
    }
}
