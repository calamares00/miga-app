package org.calamares.miga.data.sync

import org.calamares.miga.data.allergens.Allergen
import org.calamares.miga.data.model.RecipeFilter
import org.calamares.miga.data.model.RecipeOrigin
import org.calamares.miga.data.model.UNCATEGORIZED_CATEGORY_LABEL
import org.calamares.miga.data.model.searchKey
import org.calamares.miga.data.repository.OnlineMarkedRecipe

/**
 * Whether a marked online recipe matches [filter], as [applyFilter][org.calamares.miga.data.model.applyFilter]
 * does with a downloaded one, from the summary kept on the phone. Conditions the summary cannot
 * answer (utensils, ingredients, missing fields, cooked, added since) leave it out.
 */
fun OnlineMarkedRecipe.matches(filter: RecipeFilter): Boolean {
    if (filter.utensils.isNotEmpty() || filter.ingredients.isNotEmpty() || filter.missing.isNotEmpty()) return false
    if (filter.onlyCooked || filter.addedSince != null) return false
    if (filter.onlyFavorites && !isFavorite) return false
    if (filter.onlyRated && rating == null) return false
    val s = summary
    val query = searchKey(filter.query.trim())
    val matchesQuery = query.isEmpty() ||
        searchKey(s.name).contains(query) ||
        s.tags.any { searchKey(it).contains(query) } ||
        s.origin?.let { searchKey(it).contains(query) } == true ||
        s.originCountry?.let { code -> searchKey(RecipeOrigin.countryName(code)).contains(query) } == true
    val minutes = s.totalTimeMinutes ?: if (s.prepTimeMinutes == null && s.cookTimeMinutes == null) null else (s.prepTimeMinutes ?: 0) + (s.cookTimeMinutes ?: 0)
    return matchesQuery &&
        (filter.categoryNames.isEmpty() || (s.categoryName ?: UNCATEGORIZED_CATEGORY_LABEL) in filter.categoryNames) &&
        (filter.difficulties.isEmpty() || filter.difficulties.any { it.name == s.difficulty }) &&
        (filter.tags.isEmpty() || filter.tags.all { wanted -> s.tags.any { it.equals(wanted, ignoreCase = true) } }) &&
        (filter.origins.isEmpty() || RecipeOrigin.normalizeCountry(s.originCountry) in filter.origins) &&
        (filter.bookNames.isEmpty() || bookName in filter.bookNames) &&
        filter.maxMinutes.let { max -> max == null || minutes?.let { it in 1..max } == true } &&
        matchesAllergens(filter)
}

private fun OnlineMarkedRecipe.matchesAllergens(filter: RecipeFilter): Boolean {
    if (filter.withoutAllergens.isEmpty() && !filter.coeliacFriendly) return true
    val contains = summary.allergens.toSet()
    val mayContain = summary.mayContain.toSet()
    fun allowed(allergen: Allergen) = allergen.name !in contains && (filter.allowMayContain || allergen.name !in mayContain)
    return filter.withoutAllergens.all(::allowed) && (!filter.coeliacFriendly || Allergen.GLUTEN.name !in contains)
}
