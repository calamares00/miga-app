package org.calamares.miga.data.content

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeTitleCleanupTest {

    private val categories = listOf("Carnes", "Guisos y potajes", "Bebidas", "Postres")

    @Test
    fun `a caption title gets the dish name and the category it suggests`() {
        val fix = RecipeTitleCleanup.propose(
            listOf(RecipeTitleCleanup.Brief(1, "Hoy te enseño otro clásico, ternera a la jardinera, un guiso sencillo y rápido.", "Bebidas", listOf("ternera", "guisantes"))),
            categories
        ).single()
        assertEquals("Ternera a la jardinera", fix.newName)
        assertEquals("Guisos y potajes", fix.newCategory)
        assertEquals("Bebidas", fix.oldCategory)
    }

    @Test
    fun `dish names are left alone`() {
        val recipes = listOf(
            RecipeTitleCleanup.Brief(1, "Tarta de queso", "Postres", emptyList()),
            RecipeTitleCleanup.Brief(2, "Pollo al horno con patatas", "Carnes", emptyList())
        )
        assertTrue(RecipeTitleCleanup.propose(recipes, categories).isEmpty())
    }
}
