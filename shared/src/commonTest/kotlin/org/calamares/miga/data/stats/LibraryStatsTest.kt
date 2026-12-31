package org.calamares.miga.data.stats

import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.LocalDate
import kotlin.time.Duration.Companion.hours
import kotlinx.datetime.TimeZoneContext
import org.calamares.miga.data.model.Difficulty
import org.calamares.miga.data.model.Ingredient
import org.calamares.miga.data.model.IngredientGroup
import org.calamares.miga.data.model.Recipe
import org.calamares.miga.data.model.RecipeBook
import org.calamares.miga.data.model.RecipePhoto
import org.calamares.miga.data.model.StepGroup
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

class LibraryStatsTest {

    private val now = noon(2026)
    private val lastYear = noon(2025)

    /** Of the 7th of October. */
    private fun noon(year: Int) = LocalDate(year, 10, 7).atStartOfDayIn(TimeZoneContext.System.currentTimeZone()).plus(12.hours).toEpochMilliseconds()

    private fun recipe(
        id: Long,
        name: String,
        book: String = "Mamá",
        category: String? = "Arroces",
        minutes: Int? = 30,
        cooked: Int = 0,
        rating: Int? = null,
        ingredients: List<String> = listOf("Arroz", "Sal"),
        tags: List<String> = emptyList(),
        photo: Boolean = true,
        steps: Boolean = true,
        createdAt: Long = now
    ) = Recipe(
        id = id, uid = "u$id", recipeBookId = 1, recipeBookName = book, name = name, categoryId = null, categoryName = category,
        difficulty = Difficulty.EASY, prepTimeMinutes = minutes, cookTimeMinutes = null, servings = 2, notes = "", source = "",
        isFavorite = id % 2 == 0L, timesCooked = cooked, createdAt = createdAt, updatedAt = createdAt,
        photos = if (photo) listOf(RecipePhoto("file:///p/$id.jpg", true)) else emptyList(),
        ingredientGroups = listOf(IngredientGroup(null, ingredients.map { Ingredient(it, null, null) })),
        stepGroups = listOf(StepGroup(null, if (steps) listOf("Cocinar") else emptyList())),
        tags = tags, utensils = emptyList(), rating = rating
    )

    private fun compute(recipes: List<Recipe>) = LibraryStatsCalculator.compute(
        recipes, listOf(RecipeBook(1, "b", "Mamá", null)), now, uncategorized = "Sin categoría", others = "Otras", difficultyLabel = { it.name }
    )

    @Test
    fun `totals and times and rankings`() {
        val stats = compute(
            listOf(
                recipe(1, "Paella", minutes = 60, cooked = 5, rating = 5, tags = listOf("Domingo")),
                recipe(2, "Tortilla", minutes = 20, cooked = 9, rating = 4, ingredients = listOf("huevos", " Sal "), tags = listOf("domingo")),
                recipe(3, "Gazpacho", minutes = null, createdAt = lastYear, ingredients = listOf("Tomate", "sal"))
            )
        )
        assertEquals(3, stats.totalRecipes)
        assertEquals(1, stats.favorites)
        assertEquals(14, stats.timesCookedTotal)
        assertEquals(2, stats.addedThisMonth)
        assertEquals(40, stats.averageMinutes)
        assertEquals(1, stats.quickRecipes)
        assertEquals("Paella", stats.longestRecipe?.name)
        assertEquals(listOf("Tortilla", "Paella"), stats.mostCooked.map { it.name })
        assertEquals(listOf("Paella", "Tortilla"), stats.topRated.map { it.name })
        assertEquals(4.5, stats.averageRating!!, 0.001)
        assertEquals(CountEntry("Sal", 3), stats.topIngredients.first().copy(filter = null))
        assertEquals(listOf(CountEntry("Domingo", 2)), stats.topTags.map { it.copy(filter = null) })
        assertEquals(1, stats.withoutTime)
    }

    @Test
    fun `missing data and categories beyond the limit`() {
        val recipes = (1L..12L).map { recipe(it, "R$it", category = "C$it", photo = it != 1L, steps = it != 2L) } +
            recipe(13, "Sin cat", category = null)
        val stats = compute(recipes)
        assertEquals(8, stats.byCategory.size)
        assertEquals(CountEntry("Otras", 6), stats.byCategory.last())
        assertEquals(1, stats.withoutPhoto)
        assertEquals(1, stats.withoutSteps)
        assertEquals(1, stats.withoutCategory)
        assertTrue(stats.incomplete)
    }

    @Test
    fun `online books count in the totals and per book and favourites and ratings`() {
        val stats = LibraryStatsCalculator.compute(
            listOf(recipe(1, "Paella", rating = 3), recipe(2, "Tortilla")),
            listOf(RecipeBook(1, "b", "Mamá", null), RecipeBook(2, "o", "Bon Viveur", null, isOnline = true)),
            now, uncategorized = "Sin categoría", others = "Otras", difficultyLabel = { it.name },
            onlineBooks = listOf(OnlineBookCount("Bon Viveur", 2847)),
            onlineMarks = listOf(
                OnlineMarkStat(OnlineRef(2, "x"), "Croquetas", isFavorite = true, rating = 5),
                OnlineMarkStat(OnlineRef(2, "y"), "Flan", isFavorite = true, rating = null)
            )
        )
        assertEquals(2849, stats.totalRecipes)
        assertEquals(2, stats.localRecipes)
        assertEquals(2, stats.totalBooks)
        assertEquals(3, stats.favorites)
        assertEquals(2, stats.ratedRecipes)
        assertEquals(4.0, stats.averageRating!!, 0.001)
        assertEquals(listOf("Croquetas", "Paella"), stats.topRated.map { it.name })
        assertEquals(OnlineRef(2, "x"), stats.topRated.first().online)
        assertEquals(CountEntry("Bon Viveur", 2847), stats.byBook.first())
        // The rest describes the recipes on the phone.
        assertEquals(2, stats.quickRecipes)
    }

    @Test
    fun `an empty library has no averages`() {
        val stats = compute(emptyList())
        assertNull(stats.averageMinutes)
        assertNull(stats.averageRating)
        assertEquals(0, stats.totalRecipes)
        assertEquals(0, stats.localRecipes)
    }
}
