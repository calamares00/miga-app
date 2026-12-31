package org.calamares.miga.data.model

import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.Test

class RecipeOriginTest {

    @Test
    fun `flags come from the country code`() {
        assertEquals("🇲🇽", RecipeOrigin.flag("MX"))
        assertEquals("🇪🇸", RecipeOrigin.flag("es"))
        assertNull(RecipeOrigin.flag("XX"))
        assertNull(RecipeOrigin.flag(null))
    }

    @Test
    fun `the country is guessed from adjectives places and country names`() {
        assertEquals("MX", RecipeOrigin.guessCountry("Mexicana"))
        assertEquals("ES", RecipeOrigin.guessCountry("Córdoba"))
        assertEquals("ES", RecipeOrigin.guessCountry("País Vasco"))
        assertEquals("IN", RecipeOrigin.guessCountry("Cocina india"))
        assertEquals("JP", RecipeOrigin.guessCountry("Japón"))
        assertEquals("TH", RecipeOrigin.guessCountry("Thailand"))
        assertEquals("ES", RecipeOrigin.guessCountry("Granada"))
        assertNull(RecipeOrigin.guessCountry("Receta de la abuela"))
        assertNull(RecipeOrigin.guessCountry(" "))
    }

    @Test
    fun `label shows the flag with the text or the country name`() {
        assertEquals("🇪🇸 Córdoba", RecipeOrigin.label("Córdoba", "ES", "es"))
        assertEquals("🇯🇵 Japón", RecipeOrigin.label(null, "JP", "es"))
        assertEquals("Casera", RecipeOrigin.label("Casera", null, "es"))
        assertNull(RecipeOrigin.label(" ", null, "es"))
    }
}
