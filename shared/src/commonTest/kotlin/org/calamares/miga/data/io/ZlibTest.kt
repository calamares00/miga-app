package org.calamares.miga.data.io

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ZlibTest {
    private val text = "lentejas rojas, 500 g".repeat(3)

    @Test
    fun `what is compressed comes back`() {
        for (bytes in listOf(text.encodeToByteArray(), ByteArray(0), ByteArray(5000) { it.toByte() })) {
            assertContentEquals(bytes, inflate(deflate(bytes), 10_000))
        }
    }

    @Test
    fun `reads what another phone compressed`() {
        assertEquals(text, inflate("78dacb49cd2b49cd4a2c5628ca07923a0aa606060ae939440b0200bb4214f8".hexToByteArray(), 10_000)?.decodeToString())
    }

    @Test
    fun `too long and damaged give nothing`() {
        assertNull(inflate(deflate(ByteArray(1001)), 1000))
        assertEquals(1000, inflate(deflate(ByteArray(1000)), 1000)?.size)
        assertNull(inflate("hello".encodeToByteArray(), 1000))
        assertNull(inflate(deflate(text.encodeToByteArray()).copyOf(12), 1000))
        assertNull(inflate(ByteArray(0), 1000))
    }
}
