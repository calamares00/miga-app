package org.calamares.miga.ui.tips

import org.calamares.miga.data.tips.CookingTip
import org.calamares.miga.data.tips.TipCategory
import org.junit.Assert.assertEquals
import org.junit.Test

class TipShareTextTest {

    private fun tip(body: String) = CookingTip(id = "t", category = TipCategory.KITCHEN, title = "Reposo", body = body, keywords = emptyList())

    @Test
    fun boldAndItalicMarksAreNotShared() {
        assertEquals("💡 Reposo\n\nDeja reposar la masa sin moverla.\n\n— Miga", tipShareText(tip("Deja reposar *la masa* **sin moverla**.")))
    }

    @Test
    fun plainTipsAreSharedAsTheyAre() {
        assertEquals("💡 Reposo\n\nDeja reposar la masa.\n\n— Miga", tipShareText(tip("Deja reposar la masa.")))
    }
}
