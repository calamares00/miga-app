package org.calamares.miga.data.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Which shared texts are a recipe to import and which stay shopping list items. */
class RecipeLinkIntentsTest {

    @Test
    fun `an instagram link, alone or with text around`() {
        val link = "https://www.instagram.com/reel/Dc1WSDvM7Kt/?igsh=MXI5dnIy"
        assertEquals(link, RecipeLinks.recipeLinkIn(link))
        assertEquals(link, RecipeLinks.recipeLinkIn("Mira esta receta: $link."))
    }

    @Test
    fun `a page shared from the browser, with its title`() {
        assertEquals(
            "https://www.recetasdeprueba.es/tortilla",
            RecipeLinks.recipeLinkIn("Tortilla de patatas jugosa - Recetas de prueba\nhttps://www.recetasdeprueba.es/tortilla")
        )
    }

    @Test
    fun `a youtube link shared with text`() {
        assertEquals("https://youtu.be/Qx3v_Lk-9aB?si=abc", RecipeLinks.recipeLinkIn("Mira esta receta https://youtu.be/Qx3v_Lk-9aB?si=abc"))
        assertEquals("https://www.youtube.com/shorts/Qx3v_Lk-9aB", RecipeLinks.recipeLinkIn("https://www.youtube.com/shorts/Qx3v_Lk-9aB"))
    }

    @Test
    fun `lists and notes stay shopping items`() {
        assertNull(RecipeLinks.recipeLinkIn("leche\n2 kg de tomates\nhuevos"))
        assertNull(RecipeLinks.recipeLinkIn("https://a.example/1 y https://b.example/2"))
        assertNull(RecipeLinks.recipeLinkIn("${"pan, leche, huevos, ".repeat(20)} https://tienda.example/oferta"))
    }
}
