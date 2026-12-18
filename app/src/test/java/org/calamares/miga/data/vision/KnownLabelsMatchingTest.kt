package org.calamares.miga.data.vision

import org.calamares.miga.data.ai.KnownLabels
import org.calamares.miga.data.repository.DefaultCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KnownLabelsMatchingTest {

    private val known = KnownLabels(listOf("Postres", "Sopas y cremas"), listOf("Horno", "Freidora de aire", "Thermomix"))

    @Test
    fun `AI labels are filed under the existing ones`() {
        val recipe = RecipeVisionResultDto(name = "Flan", categoryName = "Postre, Clásicos", utensils = listOf("horno", "Airfryer", "Mandolina"))
            .matchedTo(known)
        assertEquals("Postres, Clásicos", recipe.categoryName)
        assertEquals(listOf("Horno", "Freidora de aire", "Mandolina"), recipe.utensils)
    }

    @Test
    fun `a new category is only created when the recipe fits none of the existing ones`() {
        val categories = KnownLabels(listOf("Entrantes", "Pastas", "Postres", "Carnes"), emptyList())
        fun categoryOf(name: String, source: String?) = RecipeVisionResultDto(name = name, categoryName = source).matchedTo(categories).categoryName
        // The kind of dish in the name wins over a vague section of the source.
        assertEquals("Pastas", categoryOf("Espaguetis con gambas", "Recetas de primeros platos"))
        assertEquals("Pastas", categoryOf("Espaguetis con gambas", null))
        // Without a clue in the name, the source's section means a built-in category.
        assertEquals("Entrantes", categoryOf("Plato del día", "Recetas de primeros platos"))
        assertEquals("Postres", categoryOf("La receta de mi abuela", "Dessert recipes"))
        // An existing category of the source is kept.
        assertEquals("Carnes", categoryOf("Espaguetis con albóndigas", "Carnes"))
        // Only what fits nothing is created.
        assertEquals("Navidad", categoryOf("Plato del día", "Navidad"))
        assertNull(categoryOf("Plato del día", null))
        // A section that says nothing about the dish is not created (cocinaconcoqui.com).
        assertNull(categoryOf("Gambones rebozados extra crujientes", "Plato principal"))
        assertNull(categoryOf("Pancake coreano de patata", "Principal"))
        assertEquals("Pastas", categoryOf("Espaguetis con gambas", "Plato principal"))
    }

    @Test
    fun `only what does not exist yet is reported as new`() {
        val labels = newLabels("Bebidas", listOf("Horno", "Mandolina"), known)
        assertEquals("Bebidas", labels.category)
        assertEquals(listOf("Mandolina"), labels.equipment)
        assertTrue(newLabels("postres", listOf("horno"), known).isEmpty)
        assertNull(newLabels(null, emptyList(), known).category)
    }

    @Test
    fun `defaults are recognised in both languages and old versions`() {
        assertTrue(DefaultCatalog.isDefaultCategory("Sopas y cremas"))
        assertFalse(DefaultCatalog.isDefaultCategory("Cremas"))
        assertTrue(DefaultCatalog.isDefaultCategory("Repostería"))
        assertTrue(DefaultCatalog.isDefaultCategory("Ice cream and sorbets"))
        assertTrue(DefaultCatalog.isDefaultCategory("desserts"))
        assertFalse(DefaultCatalog.isDefaultCategory("Recetas de la abuela"))
        assertTrue(DefaultCatalog.isDefaultEquipment("Freidora de aire"))
        assertTrue(DefaultCatalog.isDefaultEquipment("Air fryer"))
        assertFalse(DefaultCatalog.isDefaultEquipment("Thermomix TM31"))
    }
}
