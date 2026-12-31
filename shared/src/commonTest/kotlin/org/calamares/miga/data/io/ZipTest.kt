package org.calamares.miga.data.io

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import okio.Buffer
import okio.buffer
import okio.use

class ZipTest {

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = Buffer()
        ZipWriter(out).use { zip -> entries.forEach { (path, bytes) -> zip.add(path, bytes) } }
        return out.readByteArray()
    }

    @Test
    fun readsBackWhatItWrote() {
        val photo = Random(1).nextBytes(200_000)
        val zip = zip("manifest.json" to "{\"a\": 1}".encodeToByteArray(), "vacío" to ByteArray(0), "recipes/ñ/0.jpg" to photo)
        ZipReader(Buffer().write(zip)).use { reader ->
            assertEquals("manifest.json", reader.next())
            assertEquals("{\"a\": 1}", reader.content().buffer().readUtf8())
            assertEquals("vacío", reader.next())
            assertEquals("recipes/ñ/0.jpg", reader.next())
            assertContentEquals(photo, reader.content().buffer().readByteArray())
            assertNull(reader.next())
        }
    }

    @Test
    fun goesPastWhatIsNotRead() {
        val zip = zip("a" to Random(2).nextBytes(100_000), "b" to "second".encodeToByteArray())
        val reader = ZipReader(Buffer().write(zip))
        reader.next()
        reader.content().read(Buffer(), 10)
        assertEquals("b", reader.next())
        assertEquals("second", reader.content().buffer().readUtf8())
    }

    @Test
    fun readsStoredEntries() {
        // "hi", without compression and with its sizes before it, as other programs write them.
        val zip = Buffer()
            .writeIntLe(0x04034b50).writeShortLe(10).writeShortLe(0).writeShortLe(0).writeIntLe(0)
            .writeIntLe(0xd8932aac.toInt()).writeIntLe(2).writeIntLe(2).writeShortLe(1).writeShortLe(0).writeUtf8("xhi")
        val reader = ZipReader(zip)
        assertEquals("x", reader.next())
        assertEquals("hi", reader.content().buffer().readUtf8())
        assertNull(reader.next())
    }

    @Test
    fun damageIsFoundOut() {
        val zip = zip("a" to Random(3).nextBytes(1000))
        zip[200] = (zip[200] + 1).toByte()
        val reader = ZipReader(Buffer().write(zip))
        reader.next()
        assertFailsWith<IOException> { reader.content().buffer().readByteArray() }
    }

    @Test
    fun anEntryThatExpandsTooMuchIsStopped() {
        val reader = ZipReader(Buffer().write(zip("manifest.json" to ByteArray(4 * 1024 * 1024))))
        reader.next()
        assertFailsWith<TooLargeException> { reader.content().buffer().readBytesAtMost(1024 * 1024) }
    }

    @Test
    fun limitsWhatIsCopied() {
        val out = Buffer()
        Buffer().write(ByteArray(4_096)).limitedTo(4_096).copyTo(out)
        assertEquals(4_096, out.size)
        assertFailsWith<TooLargeException> { Buffer().write(ByteArray(4_097)).limitedTo(4_096).copyTo(Buffer()) }
        assertEquals("hola", Buffer().writeUtf8("hola").readTextAtMost(4))
        assertFailsWith<TooLargeException> { Buffer().writeUtf8("hola!").readTextAtMost(4) }
        assertEquals(32L, TooLargeException(32L * 1024 * 1024).limitMegabytes)
    }
}
