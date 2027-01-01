package org.calamares.miga.data.io

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.random.Random
import okio.Buffer
import okio.buffer
import okio.sink
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The app's own ZIP code against Java's, which wrote and read the files of earlier versions. */
class ZipFormatTest {
    private val photo = Random(4).nextBytes(150_000)

    @Test
    fun `reads the files of earlier versions`() {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            listOf("manifest.json" to "{}".toByteArray(), "recipes/ñ/0.jpg" to photo).forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
                zip.closeEntry()
            }
        }
        ZipReader(Buffer().write(bytes.toByteArray())).use { zip ->
            assertEquals("manifest.json", zip.next())
            assertEquals("{}", zip.content().buffer().readUtf8())
            assertEquals("recipes/ñ/0.jpg", zip.next())
            assertArrayEquals(photo, zip.content().buffer().readByteArray())
            assertNull(zip.next())
        }
    }

    @Test
    fun `other programs read its files, however many entries they have`() {
        val file = File.createTempFile("miga", ".zip")
        try {
            ZipWriter(file.sink()).use { zip ->
                zip.add("recipes/ñ/0.jpg", photo)
                repeat(70_000) { zip.add("$it", byteArrayOf(it.toByte())) }
            }
            ZipFile(file).use { zip ->
                assertEquals(70_001, zip.size())
                assertArrayEquals(photo, zip.getInputStream(zip.getEntry("recipes/ñ/0.jpg")).readBytes())
                assertArrayEquals(byteArrayOf(69_999.toByte()), zip.getInputStream(zip.getEntry("69999")).readBytes())
            }
        } finally {
            file.delete()
        }
    }
}
