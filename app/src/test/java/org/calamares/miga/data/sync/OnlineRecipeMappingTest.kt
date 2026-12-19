package org.calamares.miga.data.sync

import org.calamares.miga.data.allergens.Allergen
import org.calamares.miga.data.export.IngredientDto
import org.calamares.miga.data.export.IngredientGroupDto
import org.calamares.miga.data.export.StepGroupDto
import org.calamares.miga.data.model.Difficulty
import org.calamares.miga.data.model.HealthColorLevel
import org.calamares.miga.data.model.HealthFingerprint
import org.calamares.miga.data.model.RecipeFaq
import org.calamares.miga.data.model.RecipeTip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** An online recipe as the app's Recipe and list row, as the sync would store it. */
class OnlineRecipeMappingTest {

    private val dto = OnlineRecipeDto(
        RecipeSyncDto(
            uid = "r1", bookUid = "b1", name = " Tortilla de patatas ", categoryName = "Huevos", difficulty = "HARD",
            prepTimeMinutes = 10, cookTimeMinutes = 20, servings = 4, notes = "Poco hecha", source = "Abuela",
            isFavorite = true, rating = 5, origin = "Betanzos", originCountry = "es", schema = 4,
            ingredientGroups = listOf(IngredientGroupDto(null, listOf(IngredientDto("huevo", 6.0, null), IngredientDto("sal", null, " ", optional = true)))),
            stepGroups = listOf(StepGroupDto(null, listOf(" Batir ", "Cuajar"))),
            health = HealthSyncDto("green", "Equilibrada", 50),
            nutrition = NutritionSyncDto(320, 18.0, 20.0, 15.0, 60),
            tips = listOf(RecipeTip("Truco", "Reposar")),
            faq = listOf(RecipeFaq("¿Cebolla?", "Opcional")),
            tags = listOf("Cena", " "),
            utensils = listOf("Sartén"),
            updatedAt = 1000
        ),
        photos = listOf(
            PhotoMetaDto("p2", "r1", isCover = false, position = 1, contentType = "image/jpeg", updatedAt = 1),
            PhotoMetaDto("p1", "r1", isCover = true, position = 0, contentType = "image/jpeg", updatedAt = 2)
        )
    )

    @Test
    fun `maps the recipe as the sync stores it, with the user's own marks`() {
        val photos = listOf(OnlineCachedPhoto("p2", false, 1, "file:///b.jpg"), OnlineCachedPhoto("p1", true, 0, "file:///a.jpg"))
        val recipe = dto.toRecipe(bookId = 7, bookName = "Recetas", photos = photos, isFavorite = true, rating = 3)

        assertEquals(onlineRecipeId("r1"), recipe.id)
        assertEquals(7L, recipe.recipeBookId)
        assertEquals("Tortilla de patatas", recipe.name)
        assertEquals(Difficulty.HARD, recipe.difficulty)
        assertEquals(30, recipe.totalTimeMinutes)
        assertEquals("ES", recipe.originCountry)
        assertEquals(listOf("file:///a.jpg", "file:///b.jpg"), recipe.photos.map { it.uri })
        assertEquals("file:///a.jpg", recipe.coverPhotoUri)
        assertEquals(null, recipe.ingredientGroups.single().ingredients[1].unit)
        assertTrue(recipe.ingredientGroups.single().ingredients[1].optional)
        assertEquals(listOf("Batir", "Cuajar"), recipe.stepGroups.single().instructions)
        assertEquals(listOf("Cena"), recipe.tags)
        // Personal marks are this phone's, never the server's.
        assertTrue(recipe.isFavorite)
        assertEquals(3, recipe.rating)
        // The analyses count as current: their fingerprint is these ingredients and steps.
        val fingerprint = HealthFingerprint.compute(recipe.ingredientGroups, recipe.stepGroups)
        assertEquals(HealthColorLevel.GREEN, recipe.healthRating?.color)
        assertEquals(fingerprint, recipe.healthRating?.fingerprint)
        assertEquals(320, recipe.nutritionInfo?.caloriesPerServing)
        assertEquals(fingerprint, recipe.nutritionInfo?.fingerprint)
        assertEquals("Truco", recipe.tips.single().title)
        assertEquals("Opcional", recipe.faq.single().answer)
    }

    @Test
    fun `without the user's marks it is neither favourite nor rated`() {
        val recipe = dto.toRecipe(1, "", emptyList())
        assertEquals(false, recipe.isFavorite)
        assertNull(recipe.rating)
        assertNull(recipe.coverPhotoUri)
    }

    @Test
    fun `online ids are negative and stable, never a local recipe's`() {
        assertTrue(onlineRecipeId("abc") < 0)
        assertEquals(onlineRecipeId("abc"), onlineRecipeId("abc"))
        assertNotEquals(onlineRecipeId("abc"), onlineRecipeId("abd"))
        assertTrue(listOf("", "x", "0f8fad5b-d9cb-469f-a165-70867728950e").all { onlineRecipeId(it) < 0 })
    }

    @Test
    fun `a list row warns only about the user's allergens`() {
        val row = OnlineRecipeSummaryDto(
            uid = "r1", bookUid = "b1", name = "Flan", difficulty = "EASY", prepTimeMinutes = 10, cookTimeMinutes = null,
            allergens = listOf("EGGS", "MILK"), mayContain = listOf("GLUTEN"), updatedAt = 0, revision = 0
        )
        val summary = row.toSummary("http://server/photo", isFavorite = true, warnAbout = setOf(Allergen.MILK, Allergen.GLUTEN, Allergen.FISH))
        assertEquals(listOf(Allergen.GLUTEN, Allergen.MILK), summary.warnAllergens)
        assertEquals(10, summary.totalTimeMinutes)
        assertEquals("http://server/photo", summary.coverPhotoUri)
        assertTrue(summary.isFavorite)
        assertEquals(Difficulty.EASY, summary.difficulty)
    }

    @Test
    fun `the summary of a whole recipe points at its cover`() {
        val summary = dto.toSummaryDto()
        assertEquals("p1", summary.coverPhotoUid)
        assertEquals(2L, summary.coverPhotoVersion)
        assertEquals(2, summary.photoCount)
        assertEquals(30, summary.totalTimeMinutes)
        assertEquals("green", summary.healthColor)
    }
}
