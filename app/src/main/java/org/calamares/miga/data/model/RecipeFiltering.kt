package org.calamares.miga.data.model

import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.data.allergens.Allergen
import org.calamares.miga.data.allergens.AllergenAnalysis
import org.calamares.miga.data.allergens.AllergenLevel
import java.text.Normalizer

/** Group name used for recipes without a category, in the current app language. */
val UNCATEGORIZED_CATEGORY_LABEL: String get() = L10n.str(R.string.uncategorized)

/**
 * Filters and sorts recipes with [filter]. Shared by the book recipe list and the global search so
 * both agree on what counts as a match. Text search ignores case and accents ("cafe" finds "Café").
 */
fun List<Recipe>.applyFilter(filter: RecipeFilter): List<Recipe> {
    val query = searchKey(filter.query.trim())

    val filtered = this.filter { recipe ->
        val matchesQuery = query.isEmpty() ||
            searchKey(recipe.name).contains(query) ||
            recipe.tags.any { searchKey(it).contains(query) } ||
            recipe.ingredientGroups.any { group -> group.ingredients.any { searchKey(it.name).contains(query) } } ||
            recipe.origin?.let { searchKey(it).contains(query) } == true ||
            recipe.originCountry?.let { code -> searchKey(RecipeOrigin.countryName(code)).contains(query) } == true

        val matchesCategory = filter.categoryNames.isEmpty() ||
            filter.categoryNames.contains(recipe.categoryName ?: UNCATEGORIZED_CATEGORY_LABEL)
        val matchesDifficulty = filter.difficulties.isEmpty() || filter.difficulties.contains(recipe.difficulty)
        val matchesUtensils = filter.utensils.isEmpty() || filter.utensils.all { it in recipe.utensils }
        val matchesTags = filter.tags.isEmpty() || filter.tags.all { wanted -> recipe.tags.any { it.equals(wanted, ignoreCase = true) } }
        val matchesIngredients = filter.ingredients.isEmpty() || filter.ingredients.all { wanted ->
            recipe.ingredientGroups.any { group -> group.ingredients.any { it.name.equals(wanted, ignoreCase = true) } }
        }
        val matchesFavorite = !filter.onlyFavorites || recipe.isFavorite
        val matchesOrigin = filter.origins.isEmpty() || recipe.originCountry in filter.origins

        val matchesStats = (filter.bookNames.isEmpty() || recipe.recipeBookName in filter.bookNames) &&
            filter.missing.all { it.isMissingIn(recipe) } &&
            (filter.maxMinutes == null || recipe.totalTimeMinutes?.let { it in 1..filter.maxMinutes } == true) &&
            (!filter.onlyCooked || recipe.timesCooked > 0) &&
            (!filter.onlyRated || recipe.rating != null) &&
            (filter.addedSince == null || recipe.createdAt >= filter.addedSince)

        matchesQuery && matchesCategory && matchesDifficulty && matchesUtensils && matchesTags && matchesIngredients &&
            matchesFavorite && matchesOrigin && matchesStats && recipe.matchesAllergens(filter)
    }

    return when (filter.sortOption) {
        SortOption.NAME_ASC -> filtered.sortedBy { it.name.lowercase() }
        SortOption.RECENT -> filtered.sortedByDescending { it.createdAt }
        // Without a date they go last, by name.
        SortOption.PUBLISHED -> filtered.sortedWith(compareByDescending<Recipe> { it.publishedAt ?: Long.MIN_VALUE }.thenBy { it.name.lowercase() })
        SortOption.EDITED -> filtered.sortedWith(compareByDescending<Recipe> { it.editedAt ?: Long.MIN_VALUE }.thenBy { it.name.lowercase() })
        SortOption.MOST_COOKED -> filtered.sortedByDescending { it.timesCooked }
        SortOption.PREP_TIME -> filtered.sortedBy { it.prepTimeMinutes ?: Int.MAX_VALUE }
        SortOption.BEST_RATED -> filtered.sortedByDescending { it.rating ?: -1 }
    }
}

/** The allergen conditions of [filter]; the analysis only runs when one is set. */
private fun Recipe.matchesAllergens(filter: RecipeFilter): Boolean {
    if (filter.withoutAllergens.isEmpty() && !filter.coeliacFriendly) return true
    val allergens = AllergenAnalysis.ofRecipe(this)
    val worstAllowed = if (filter.allowMayContain) AllergenLevel.MAY_CONTAIN else AllergenLevel.FREE
    return filter.withoutAllergens.all { allergens.level(it) <= worstAllowed } &&
        (!filter.coeliacFriendly || allergens.level(Allergen.GLUTEN) != AllergenLevel.CONTAINS)
}

/** Lowercase text without diacritics, for accent-insensitive search ("Café" -> "cafe"). */
fun searchKey(text: String): String =
    Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(DIACRITICS, "")

private val DIACRITICS = Regex("\\p{Mn}+")
