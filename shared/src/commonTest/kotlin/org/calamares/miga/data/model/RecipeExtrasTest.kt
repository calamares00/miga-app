package org.calamares.miga.data.model

import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.Test

class RecipeExtrasTest {

    @Test
    fun `tips and questions survive their column`() {
        val tips = listOf(RecipeTip("Reposar", "Deja reposar la masa.", "BAKING"))
        val faq = listOf(RecipeFaq("¿Se congela?", "Sí."))
        assertEquals(tips, RecipeExtrasJson.decodeTips(RecipeExtrasJson.encodeTips(tips)))
        assertEquals(faq, RecipeExtrasJson.decodeFaq(RecipeExtrasJson.encodeFaq(faq)))
    }

    @Test
    fun `empty ones are not kept and a tip with only a text shows it as its title`() {
        assertNull(RecipeExtrasJson.encodeTips(listOf(RecipeTip(" ", " "))))
        assertNull(RecipeExtrasJson.encodeFaq(listOf(RecipeFaq("¿Sí?", " "))))
        assertEquals(listOf(RecipeTip("Usa panko", "", "KITCHEN")), listOf(RecipeTip("", " Usa panko ", "")).cleanedTips())
    }

    @Test
    fun `an unreadable column reads as none`() {
        assertEquals(emptyList<RecipeTip>(), RecipeExtrasJson.decodeTips("not json"))
        assertEquals(emptyList<RecipeFaq>(), RecipeExtrasJson.decodeFaq(null))
    }
}
