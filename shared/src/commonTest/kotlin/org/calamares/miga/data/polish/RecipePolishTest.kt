package org.calamares.miga.data.polish

import org.calamares.miga.data.ai.decodeAiJson
import org.calamares.miga.data.export.IngredientDto
import org.calamares.miga.data.export.IngredientGroupDto
import org.calamares.miga.data.export.StepGroupDto
import org.calamares.miga.data.model.Difficulty
import org.calamares.miga.data.model.Ingredient
import org.calamares.miga.data.model.IngredientGroup
import org.calamares.miga.data.model.Recipe
import org.calamares.miga.data.model.RecipeFaq
import org.calamares.miga.data.model.RecipeTip
import org.calamares.miga.data.model.StepGroup
import org.calamares.miga.data.vision.RecipeVisionResultDto
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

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

    @Test
    fun `an answer that loses an ingredient is rejected`() {
        val answer = """
            {"name": "Tortilla", "ingredientGroups": [{"name": null, "ingredients": [{"name": "patata", "quantity": 1, "unit": "kg"}]}],
             "stepGroups": [{"name": null, "instructions": ["Uno.", "Dos."]}]}
        """.trimIndent()
        assertFailsWith<IllegalStateException> { decodeAiJson(PolishedRecipeDto.serializer(), answer).toPolished(recipe) }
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
    fun `section titles read as ingredients may become group names`() {
        val sections = recipe.copy(
            ingredientGroups = listOf(IngredientGroup(null, listOf(
                Ingredient("harina", 100.0, "g"), Ingredient("agua", 50.0, "ml"), Ingredient("cobertura", null, null),
                Ingredient("nata", 200.0, "ml"), Ingredient("para decorar:", null, null), Ingredient("cerezas", 6.0, null)
            )))
        )
        val answer = """
            {"name": "Tartaletas", "ingredientGroups": [{"name": null, "ingredients": [{"name": "harina", "quantity": 100, "unit": "g"}, {"name": "agua", "quantity": 50, "unit": "ml"}]},
             {"name": "Para la cobertura", "ingredients": [{"name": "nata", "quantity": 200, "unit": "ml"}]},
             {"name": "Para decorar", "ingredients": [{"name": "cerezas", "quantity": 6}]}],
             "stepGroups": [{"name": null, "instructions": ["Uno.", "Dos."]}]}
        """.trimIndent()
        val polished = decodeAiJson(PolishedRecipeDto.serializer(), answer).toPolished(sections)
        assertEquals(listOf(null, "Para la cobertura", "Para decorar"), polished.ingredientGroups.map { it.name })
    }

    @Test
    fun `repeated ingredients may go to the part of the dish they are for`() {
        val repeated = recipe.copy(
            ingredientGroups = listOf(IngredientGroup(null, listOf(
                Ingredient("pollo", 600.0, "g"), Ingredient("sal", 1.0, "cucharadita"), Ingredient("cebolla", 1.0, null), Ingredient("sal", 1.0, "cucharadita")
            )))
        )
        val answer = """
            {"name": "Pollo tikka masala", "ingredientGroups": [{"name": "Para el marinado", "ingredients": [{"name": "pollo", "quantity": 600, "unit": "g"}, {"name": "sal", "quantity": 1, "unit": "cucharadita"}]},
             {"name": "Para la salsa", "ingredients": [{"name": "cebolla", "quantity": 1}, {"name": "sal", "quantity": 1, "unit": "cucharadita"}]}],
             "stepGroups": [{"name": null, "instructions": ["Uno.", "Dos."]}]}
        """.trimIndent()
        val polished = decodeAiJson(PolishedRecipeDto.serializer(), answer).toPolished(repeated)
        assertEquals(listOf(2, 2), polished.ingredientGroups.map { it.ingredients.size })
    }

    @Test
    fun `tips and questions are read with a known category and times only fill what is missing`() {
        val answer = """
            {"name": "Croquetas", "ingredientGroups": [{"name": null, "ingredients": [{"name": "pollo", "quantity": 600, "unit": "g"}, {"name": "cebolla", "quantity": 1}]}],
             "stepGroups": [{"name": null, "instructions": ["Uno.", "Dos."]}],
             "tips": [{"category": "preserving", "title": "Congélalas rebozadas", "body": "Fríelas sin descongelar."}, {"category": "OTHER", "title": " ", "body": "Panko para más crujiente."}],
             "faq": [{"question": "¿Se pueden hacer al horno?", "answer": "Sí, a 180 °C."}, {"question": "¿Vacía?", "answer": " "}],
             "prepTimeMinutes": 20, "cookTimeMinutes": 15}
        """.trimIndent()
        val polished = decodeAiJson(PolishedRecipeDto.serializer(), answer).toPolished(recipe.copy(prepTimeMinutes = 10, cookTimeMinutes = null))
        assertEquals(listOf(RecipeTip("Congélalas rebozadas", "Fríelas sin descongelar.", "PRESERVING"), RecipeTip("Panko para más crujiente.", "", "KITCHEN")), polished.tips)
        assertEquals(listOf(RecipeFaq("¿Se pueden hacer al horno?", "Sí, a 180 °C.")), polished.faq)
        assertNull(polished.prepTimeMinutes)
        assertEquals(15, polished.cookTimeMinutes)
    }

    @Test
    fun `an answer without the recipe's tips keeps them`() {
        val tips = listOf(RecipeTip("Reposar", "Deja reposar la masa.", "BAKING"))
        val answer = """{"name": "Croquetas", "ingredientGroups": [{"name": null, "ingredients": [{"name": "pollo", "quantity": 600, "unit": "g"}, {"name": "cebolla", "quantity": 1}]}], "stepGroups": [{"name": null, "instructions": ["Uno.", "Dos."]}]}"""
        assertEquals(tips, decodeAiJson(PolishedRecipeDto.serializer(), answer).toPolished(recipe.copy(tips = tips)).tips)
    }

    @Test
    fun `the source goes after the recipe only when there is one`() {
        assertEquals(false, buildPolishPrompt(recipe).contains("What the source says"))
        val prompt = buildPolishPrompt(recipe, "Se pueden congelar.")
        assertEquals(true, prompt.endsWith("What the source says:\nSe pueden congelar."))
    }

    @Test
    fun `the source of a standard page gives its ingredients and steps`() {
        val text = PolishSource.recipeText(
            RecipeVisionResultDto(
                notes = "Cochinillo de fiesta.",
                cookTimeMinutes = 160,
                ingredientGroups = listOf(IngredientGroupDto(null, listOf(IngredientDto("agua", 200.0, "ml"), IngredientDto("sal", null, null)))),
                stepGroups = listOf(StepGroupDto(null, listOf("Asa el cochinillo.", "Dora 10 minutos a 220 °C.")))
            )
        )
        assertTrue(text.startsWith("Cochinillo de fiesta.\n\nCooking: 160 min\n"), text)
        assertTrue(Regex("Ingredients:\n- 200 ml (de )?agua\n- sal\n").containsMatchIn(text), text)
        assertTrue(text.endsWith("Steps:\n- Asa el cochinillo.\n- Dora 10 minutos a 220 °C."), text)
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
