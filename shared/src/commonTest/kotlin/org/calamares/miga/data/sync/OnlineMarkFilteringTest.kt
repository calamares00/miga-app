package org.calamares.miga.data.sync

import org.calamares.miga.data.allergens.Allergen
import org.calamares.miga.data.model.Difficulty
import org.calamares.miga.data.model.RecipeFilter
import org.calamares.miga.data.repository.OnlineMarkedRecipe
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test

class OnlineMarkFilteringTest {

    private fun marked(isFavorite: Boolean = true, rating: Int? = null) = OnlineMarkedRecipe(
        bookId = 7, bookName = "Bon Viveur", connectionId = 1,
        summary = OnlineRecipeSummaryDto(
            uid = "r1", bookUid = "b1", name = "Croquetas de jamón", categoryName = "Entrantes", difficulty = "MEDIUM",
            prepTimeMinutes = 20, cookTimeMinutes = 15, tags = listOf("Tapas"), allergens = listOf("GLUTEN", "MILK"), mayContain = listOf("EGGS")
        ),
        isFavorite = isFavorite, rating = rating
    )

    @Test
    fun `favourites and ratings`() {
        assertTrue(marked().matches(RecipeFilter(onlyFavorites = true)))
        assertFalse(marked(isFavorite = false, rating = 4).matches(RecipeFilter(onlyFavorites = true)))
        assertTrue(marked(isFavorite = false, rating = 4).matches(RecipeFilter(onlyRated = true)))
        assertFalse(marked().matches(RecipeFilter(onlyRated = true)))
    }

    @Test
    fun `text and category and difficulty and tags and book and time`() {
        val filter = RecipeFilter(onlyFavorites = true)
        assertTrue(marked().matches(filter.copy(query = "jamon")))
        assertTrue(marked().matches(filter.copy(query = "tapas")))
        assertFalse(marked().matches(filter.copy(query = "flan")))
        assertTrue(marked().matches(filter.copy(categoryNames = setOf("Entrantes"), difficulties = setOf(Difficulty.MEDIUM))))
        assertFalse(marked().matches(filter.copy(difficulties = setOf(Difficulty.EASY))))
        assertTrue(marked().matches(filter.copy(tags = setOf("tapas"), bookNames = setOf("Bon Viveur"))))
        assertTrue(marked().matches(filter.copy(maxMinutes = 35)))
        assertFalse(marked().matches(filter.copy(maxMinutes = 30)))
    }

    @Test
    fun `allergens and conditions the summary cannot answer`() {
        val filter = RecipeFilter(onlyFavorites = true)
        assertFalse(marked().matches(filter.copy(withoutAllergens = setOf(Allergen.MILK))))
        assertFalse(marked().matches(filter.copy(withoutAllergens = setOf(Allergen.EGGS))))
        assertTrue(marked().matches(filter.copy(withoutAllergens = setOf(Allergen.EGGS), allowMayContain = true)))
        assertFalse(marked().matches(filter.copy(coeliacFriendly = true)))
        assertFalse(marked().matches(filter.copy(ingredients = setOf("Jamón"))))
    }
}
