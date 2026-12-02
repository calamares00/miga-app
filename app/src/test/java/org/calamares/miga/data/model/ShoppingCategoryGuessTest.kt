package org.calamares.miga.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShoppingCategoryGuessTest {

    private val dairy = 8L
    private val drinks = 20L

    @Test
    fun `milk is dairy, not a plant drink`() {
        val matches = listOf(
            "Leche de almendras" to drinks, "Leche de avena" to drinks, "Leche de coco" to drinks, "Leche de soja" to drinks,
            "Leche de cabra" to dairy, "Leche desnatada" to dairy, "Leche entera" to dairy, "Leche semidesnatada" to dairy
        )
        assertEquals(dairy, ShoppingCategoryGuess.pick(matches))
    }

    @Test
    fun `the most common category wins, and a real tie gives none`() {
        assertEquals(1L, ShoppingCategoryGuess.pick(listOf("Limón" to 1L, "Lima" to 1L, "Limón en conserva" to 2L)))
        assertNull(ShoppingCategoryGuess.pick(listOf("Queso fresco" to 1L, "Queso vegano" to 2L)))
        assertNull(ShoppingCategoryGuess.pick(emptyList()))
    }
}
