package org.calamares.miga.data.search

import org.calamares.miga.data.model.RecipeFaq
import org.calamares.miga.data.model.RecipeTip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipePageTipsTest {

    private val html = """
        <h2>¿Qué llevan estas croquetas?</h2><p>Carrilleras, leche y harina.</p>
        <h2 class="wp-block-heading">Consejos y trucos para hacer estas croquetas</h2>
        <ul><li><strong>No calientes el aceite en exceso:</strong> así se doran por fuera.</li><li>El panko les da un acabado más crujiente. Pero vale pan rallado.</li></ul>
        <h2>Paso a paso</h2><p>Haz la bechamel.</p>
        <h2>Preguntas frecuentes</h2>
        <h3>¿Puedo congelar las croquetas?</h3><p>¡Sí! Congélalas ya rebozadas.</p><p>Fríelas sin descongelar.</p>
        <h3>¿Se pueden hacer en airfryer?</h3><p>Sí, a 180 &ordm;C.</p>
        <h2>Recetas relacionadas</h2><p>Croquetas de jamón</p>
        <script>{"notes": "<h2>Notas</h2><p>no</p>"}</script>
        <div class="recipe-card-notes"><h3>Notas</h3><p>¿Has hecho esta receta? ¡Etiquétame en Instagram!</p><p>Aguantan 3 días en la nevera.</p></div>
    """.trimIndent()

    @Test
    fun `tips are titled by their bold text or first sentence`() {
        assertEquals(
            listOf(
                RecipeTip("No calientes el aceite en exceso", "Así se doran por fuera."),
                RecipeTip("El panko les da un acabado más crujiente.", "Pero vale pan rallado.")
            ),
            RecipePageTips.read(html).tips
        )
    }

    @Test
    fun `questions take the text after them as their answer`() {
        assertEquals(
            listOf(
                RecipeFaq("¿Puedo congelar las croquetas?", "¡Sí! Congélalas ya rebozadas. Fríelas sin descongelar."),
                RecipeFaq("¿Se pueden hacer en airfryer?", "Sí, a 180 ºC.")
            ),
            RecipePageTips.read(html).faq
        )
    }

    @Test
    fun `the card's notes are kept without the social media lines`() {
        assertEquals("Aguantan 3 días en la nevera.", RecipePageTips.read(html).notes)
    }

    @Test
    fun `a page without tips gives nothing`() {
        assertTrue(RecipePageTips.read("<h2>Ingredientes</h2><p>Harina</p><h2>Paso a paso</h2><p>Mezcla.</p>").isEmpty)
    }

    @Test
    fun `the description is not repeated in the notes`() {
        assertEquals("", RecipePageTips.read("<h2>Notas</h2><p>Unas croquetas cremosas.</p>", skip = "Unas croquetas cremosas.").notes)
    }
}
