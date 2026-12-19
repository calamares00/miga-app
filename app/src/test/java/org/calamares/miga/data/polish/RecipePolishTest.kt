package org.calamares.miga.data.polish

import org.calamares.miga.data.ai.decodeAiJson
import org.calamares.miga.data.model.Difficulty
import org.calamares.miga.data.model.Ingredient
import org.calamares.miga.data.model.IngredientGroup
import org.calamares.miga.data.model.Recipe
import org.calamares.miga.data.model.StepGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecipePolishTest {

    private val recipe = Recipe(
        id = 1L,
        uid = "uid-1",
        recipeBookId = 1L,
        recipeBookName = "Libro",
        name = "tortilla de patatas",
        categoryId = null,
        categoryName = null,
        difficulty = Difficulty.EASY,
        prepTimeMinutes = null,
        cookTimeMinutes = null,
        servings = 4,
        notes = "",
        source = "",
        isFavorite = false,
        timesCooked = 0,
        createdAt = 0L,
        updatedAt = 0L,
        photos = emptyList(),
        ingredientGroups = listOf(IngredientGroup(null, listOf(Ingredient("Patatas", 1.0, "kg"), Ingredient("huevos", 6.0, null)))),
        stepGroups = listOf(StepGroup(null, listOf("pelar y freir las patatas 20 min", "batir los huevos y cuajar"))),
        tags = emptyList(),
        utensils = emptyList()
    )

    @Test
    fun `the improved texts are read and step numbers removed`() {
        val answer = """
            {"name": "Tortilla de patatas", "notes": "Sírvela templada.",
             "ingredientGroups": [{"name": null, "ingredients": [{"name": "patata", "quantity": 1, "unit": "kg"}, {"name": "huevo", "quantity": 6, "unit": null}]}],
             "stepGroups": [{"name": null, "instructions": ["1. Pela las *patatas* y fríelas **20 minutos**.", "Bate los *huevos*.", "2) Cuaja la tortilla a **fuego medio**."]}],
             "changes": ["Ortografía corregida", "Pasos más claros"]}
        """.trimIndent()
        val polished = decodeAiJson(PolishedRecipeDto.serializer(), answer).toPolished(recipe)
        assertEquals("Tortilla de patatas", polished.name)
        // The recipe had no notes: the model does not get to add some.
        assertEquals("", polished.notes)
        // Times, heat and ingredients are styled by the app: the marks the model put on them go.
        assertEquals(
            listOf("Pela las patatas y fríelas 20 minutos.", "Bate los huevos.", "Cuaja la tortilla a fuego medio."),
            polished.stepGroups.single().instructions
        )
        assertNull(polished.ingredientGroups.single().ingredients[1].unit)
        assertEquals(2, polished.changes.size)
    }

    @Test(expected = IllegalStateException::class)
    fun `an answer that loses an ingredient is rejected`() {
        val answer = """
            {"name": "Tortilla", "ingredientGroups": [{"name": null, "ingredients": [{"name": "patata", "quantity": 1, "unit": "kg"}]}],
             "stepGroups": [{"name": null, "instructions": ["Uno.", "Dos."]}]}
        """.trimIndent()
        decodeAiJson(PolishedRecipeDto.serializer(), answer).toPolished(recipe)
    }

    @Test
    fun `a long recipe may join a piece cut off from an ingredient`() {
        val long = recipe.copy(
            ingredientGroups = listOf(IngredientGroup(null, (1..9).map { Ingredient("ingrediente $it", 1.0, null) } + Ingredient("Thermomix", null, null)))
        )
        val answer = """
            {"name": "Tortilla", "ingredientGroups": [{"name": null, "ingredients": [${(1..9).joinToString { "{\"name\": \"ingrediente $it\", \"quantity\": 1}" }}]}],
             "stepGroups": [{"name": null, "instructions": ["Uno.", "Dos."]}]}
        """.trimIndent()
        assertEquals(9, decodeAiJson(PolishedRecipeDto.serializer(), answer).toPolished(long).ingredientGroups.single().ingredients.size)
    }

    @Test
    fun `notes that only spoke of the import may end up empty`() {
        val withNotes = recipe.copy(notes = "La página solo muestra los ingredientes.")
        val answer = """
            {"name": "Tortilla", "notes": "", "ingredientGroups": [{"name": null, "ingredients": [{"name": "patata", "quantity": 1, "unit": "kg"},
             {"name": "huevo", "quantity": 6, "unit": null}]}],
             "stepGroups": [{"name": null, "instructions": ["Uno.", "Dos."]}]}
        """.trimIndent()
        assertEquals("", decodeAiJson(PolishedRecipeDto.serializer(), answer).toPolished(withNotes).notes)
    }

    @Test
    fun `an optional note in the name becomes the flag`() {
        val answer = """
            {"name": "Tortilla", "ingredientGroups": [{"name": null, "ingredients": [{"name": "patata", "quantity": 1, "unit": "kg"},
             {"name": "huevo", "quantity": 6, "unit": null}, {"name": "cebolla (opcional)", "quantity": 1, "unit": null}]}],
             "stepGroups": [{"name": null, "instructions": ["Uno.", "Dos."]}]}
        """.trimIndent()
        val ingredients = decodeAiJson(PolishedRecipeDto.serializer(), answer).toPolished(recipe).ingredientGroups.single().ingredients
        assertEquals("cebolla", ingredients[2].name)
        assertEquals(true, ingredients[2].optional)
        assertEquals(false, ingredients[0].optional)
    }

    @Test
    fun `optional markers are recognised in both languages`() {
        assertEquals("perejil" to true, org.calamares.miga.data.model.splitOptionalMarker("perejil (opcional)"))
        assertEquals("Parsley" to true, org.calamares.miga.data.model.splitOptionalMarker("Parsley, optional"))
        assertEquals("nata" to true, org.calamares.miga.data.model.splitOptionalMarker("nata - opcional"))
        assertEquals("pan opcionalmente tostado" to false, org.calamares.miga.data.model.splitOptionalMarker("pan opcionalmente tostado"))
        assertEquals("Optional" to false, org.calamares.miga.data.model.splitOptionalMarker("Optional"))
    }

    @Test
    fun `a warning in bold stays`() {
        val answer = """
            {"name": "Tortilla de patatas", "notes": "",
             "ingredientGroups": [{"name": null, "ingredients": [{"name": "patata", "quantity": 1, "unit": "kg"}, {"name": "huevo", "quantity": 6, "unit": null}]}],
             "stepGroups": [{"name": null, "instructions": ["Fríe las *patatas* **sin que se doren**.", "Cuaja a fuego medio-**fuerte**."]}],
             "changes": []}
        """.trimIndent()
        assertEquals(
            listOf("Fríe las patatas **sin que se doren**.", "Cuaja a fuego medio-fuerte."),
            decodeAiJson(PolishedRecipeDto.serializer(), answer).toPolished(recipe).stepGroups.single().instructions
        )
    }
}
