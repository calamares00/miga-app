package org.calamares.miga.ui

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import org.calamares.miga.L10n
import org.calamares.miga.PluralId
import org.calamares.miga.TextId
import org.calamares.miga.TextSource
import org.calamares.miga.ui.common.decimalText
import org.calamares.miga.ui.common.qrImage
import org.calamares.miga.ui.common.qrModules
import org.calamares.miga.ui.common.wholeNumberText

class PhonePiecesTest {
    @BeforeTest
    fun spanish() {
        L10n.source = object : TextSource {
            override val language = "es"
            override fun text(id: TextId, args: Array<out Any?>) = ""
            override fun plural(id: PluralId, count: Int, args: Array<out Any?>) = ""
        }
    }

    @AfterTest
    fun reset() {
        L10n.source = null
    }

    @Test
    fun numbersHaveTheDecimalsAskedFor() {
        // The Spanish of Spain writes a comma and the one of America, the simulator's, a point.
        assertEquals("4.5", decimalText(4.46).replace(',', '.'))
        assertEquals("0.25", decimalText(0.25, decimals = 2).replace(',', '.'))
        assertEquals("1234567", wholeNumberText(1_234_567).filter { it.isDigit() })
    }

    @Test
    fun aQrCodeHasTheSizeAskedFor() {
        assertNotNull(qrModules("miga://lista"), "the system makes no codes")
        val image = assertNotNull(qrImage("miga://lista?i=leche;2 kg de tomates", 600))
        assertEquals(600, image.width, "width")
        assertEquals(image.width, image.height)
    }

    @Test
    fun aTextTooLongForAQrCodeGivesNone() {
        assertNull(qrImage("tomate ".repeat(1000), 600))
    }
}
