package org.calamares.miga.data.support

import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.decoder.Decoder
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** The codes drawn on iPhone, read with the library that Android uses. */
class QrCodeTest {
    @Test
    fun `codes of every size are read back without a single error`() {
        val sizes = mutableSetOf<Int>()
        for (length in 1..2331 step 10) {
            val text = (0 until length).joinToString("") { ('!' + (it * 7 + length) % 90).toString() }
            val code = checkNotNull(QrCode.of(text)) { "no code for $length bytes" }
            val read = Decoder().decode(code.matrix())
            assertEquals(text, read.text)
            assertEquals("$length bytes", 0, read.errorsCorrected)
            assertEquals(ErrorCorrectionLevel.M.toString(), read.ecLevel)
            sizes += code.size
        }
        assertEquals(40, sizes.size)
    }

    @Test
    fun `accents and symbols survive`() {
        val text = "miga://lista?i=piñones;½ kg de jamón 🍅"
        assertEquals(text, Decoder().decode(checkNotNull(QrCode.of(text)).matrix()).text)
    }

    @Test
    fun `a text that does not fit gives none`() {
        assertNotNull(QrCode.of("a".repeat(2331)))
        assertNull(QrCode.of("a".repeat(2332)))
    }

    private fun QrCode.matrix() = BitMatrix(size).also { matrix ->
        for (y in 0 until size) for (x in 0 until size) if (this[x, y]) matrix.set(x, y)
    }
}
