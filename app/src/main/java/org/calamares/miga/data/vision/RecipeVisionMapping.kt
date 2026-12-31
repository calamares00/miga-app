package org.calamares.miga.data.vision

import org.calamares.miga.AppLocale
import org.calamares.miga.data.model.cleanedFaq
import org.calamares.miga.data.model.cleanedTips
import org.calamares.miga.data.model.splitOptionalMarker
import org.calamares.miga.data.ai.KnownLabels
import org.calamares.miga.data.model.BuiltInCategory
import org.calamares.miga.data.model.CatalogMatching
import org.calamares.miga.data.model.Difficulty
import org.calamares.miga.data.model.Ingredient
import org.calamares.miga.data.model.IngredientGroup
import org.calamares.miga.data.model.KitchenEquipment
import org.calamares.miga.data.model.RecipeCategories
import org.calamares.miga.data.model.RecipeDraft
import org.calamares.miga.data.model.RecipeOrigin
import org.calamares.miga.data.model.StepGroup

/**
 * Converts an image recognition result straight into a [RecipeDraft] ready to save, without going
 * through the editor's mutable state (unlike
 * [org.calamares.miga.ui.editor.RecipeEditorViewModel.applyVisionResult]). Used by bulk import,
 * where each photo is saved without interactive review.
 */
fun RecipeVisionResultDto.toRecipeDraft(bookId: Long): RecipeDraft {
    /**
     * Same rule as the interactive editor: the first entry of a comma-separated category is the
     * recipe category and the rest become tags.
     */
    val categoryParts = categoryName?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
    return RecipeDraft(
        recipeBookId = bookId,
        name = name,
        categoryName = categoryParts.firstOrNull(),
        difficulty = Difficulty.parse(difficulty),
        prepTimeMinutes = prepTimeMinutes,
        cookTimeMinutes = cookTimeMinutes,
        servings = servings.coerceIn(1, 99),
        notes = notes,
        source = source,
        isFavorite = false,
        photos = emptyList(),
        ingredientGroups = ingredientGroups.map { group ->
            IngredientGroup(
                name = group.name,
                ingredients = group.ingredients.filter { it.name.isNotBlank() }
                    .map {
                        // A model may still write "(opcional)" in the name instead of the flag.
                        val (name, marked) = splitOptionalMarker(it.name)
                        Ingredient(name = name, quantity = it.quantity, unit = it.unit?.trim()?.takeIf { u -> u.isNotBlank() }, optional = it.optional || marked)
                    }
            )
        }.ifEmpty { listOf(IngredientGroup(name = null, ingredients = emptyList())) },
        stepGroups = stepGroups.map { group ->
            StepGroup(name = group.name, instructions = group.instructions.map { it.trim() }.filter { it.isNotBlank() })
        }.ifEmpty { listOf(StepGroup(name = null, instructions = emptyList())) },
        tagNames = (tags + categoryParts.drop(1)).distinct(),
        utensilNames = KitchenEquipment.clean(utensils, if (AppLocale.locale().language == "es") "es" else "en"),
        origin = origin?.trim()?.ifEmpty { null },
        originCountry = RecipeOrigin.normalizeCountry(originCountry) ?: origin?.let(RecipeOrigin::guessCountry),
        tips = recipeTips.cleanedTips(),
        faq = faq.cleanedFaq()
    )
}

private val DIFFICULTY_ORDER = listOf("EASY", "MEDIUM", "HARD")

/**
 * Several recipes found on the same pages joined into one: each becomes named ingredient and step
 * groups (its own sub-groups keep their names, prefixed with the recipe when there is more than
 * one), times are added up, and tags, equipment and dish photos are combined.
 */
fun List<RecipeVisionResultDto>.mergedIntoOne(): RecipeVisionResultDto {
    if (size == 1) return first()
    fun groupName(recipe: RecipeVisionResultDto, group: String?) = if (group.isNullOrBlank()) recipe.name else "${recipe.name}: $group"
    fun sumOrNull(values: List<Int?>) = values.filterNotNull().takeIf { it.isNotEmpty() }?.sum()
    return RecipeVisionResultDto(
        name = joinToString(" · ") { it.name.trim() },
        categoryName = firstNotNullOfOrNull { it.categoryName?.takeIf { name -> name.isNotBlank() } },
        difficulty = maxByOrNull { DIFFICULTY_ORDER.indexOf(Difficulty.parse(it.difficulty).name) }?.difficulty ?: "MEDIUM",
        prepTimeMinutes = sumOrNull(map { it.prepTimeMinutes }),
        cookTimeMinutes = sumOrNull(map { it.cookTimeMinutes }),
        servings = maxOf { it.servings },
        notes = filter { it.notes.isNotBlank() }.joinToString("\n\n") { "${it.name}: ${it.notes.trim()}" },
        source = map { it.source.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(" · "),
        ingredientGroups = flatMap { recipe ->
            recipe.ingredientGroups.filter { it.ingredients.isNotEmpty() }.map { it.copy(name = groupName(recipe, it.name)) }
        },
        stepGroups = flatMap { recipe ->
            recipe.stepGroups.filter { it.instructions.isNotEmpty() }.map { it.copy(name = groupName(recipe, it.name)) }
        },
        tags = flatMap { it.tags }.distinctBy { it.trim().lowercase() },
        utensils = flatMap { it.utensils }.distinctBy { it.trim().lowercase() },
        origin = firstNotNullOfOrNull { it.origin?.takeIf { origin -> origin.isNotBlank() } },
        originCountry = firstNotNullOfOrNull { it.originCountry?.takeIf { code -> code.isNotBlank() } },
        dishPhotos = flatMap { it.dishPhotos }.take(3),
        recipeTips = flatMap { it.recipeTips },
        faq = flatMap { it.faq }
    )
}

/**
 * This recipe with its category and equipment written as the user's existing ones when one fits
 * ("Postre" -> "Postres", "Tartas" -> "Repostería", "Horno eléctrico" -> "Horno"), so saving it does not create near
 * duplicates. The model is asked to do this already; this catches what it misses.
 */
fun RecipeVisionResultDto.matchedTo(known: KnownLabels): RecipeVisionResultDto {
    val parts = categoryName?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
    fun existing(builtIn: BuiltInCategory?) = builtIn?.let { known.categories.firstOrNull { RecipeCategories.named(it) == builtIn } }
    // A category is only created when the recipe fits none of the user's: first the source's
    // category as one of them, then the kind of dish its name says ("Espaguetis con gambas" from
    // "Recetas de primeros platos" goes to Pastas), then the built-in category the source's means.
    val byDish by lazy { categoryByDish(name, ingredientGroups.flatMap { group -> group.ingredients.map { it.name } }, known) }
    // A source category that says nothing about the dish ("Plato principal") is not created.
    val category = parts.firstOrNull()?.takeUnless { RecipeCategories.isGeneric(it) }?.let { source ->
        CatalogMatching.bestMatch(source, known.categories)
            ?: byDish
            ?: existing(RecipeCategories.builtInFor(source))
            ?: source
    } ?: byDish
    return copy(
        categoryName = (listOfNotNull(category) + parts.drop(1)).joinToString(", ").ifEmpty { null },
        utensils = utensils.map { name -> matchEquipment(name, known.equipment) }.distinctBy { KitchenEquipment.key(it) }
    )
}

/**
 * The user's category for the kind of dish [name] says (see [RecipeCategories.forRecipe]), or
 * null when it says none or the user has no such category.
 */
fun categoryByDish(name: String, ingredients: List<String>, known: KnownLabels): String? =
    RecipeCategories.forRecipe(name, ingredients)?.let { builtIn -> known.categories.firstOrNull { RecipeCategories.named(it) == builtIn } }

private fun matchEquipment(name: String, existing: List<String>): String {
    val byKey = existing.associateBy { KitchenEquipment.key(it) }
    (listOf(name) + KitchenEquipment.equivalents(name)).forEach { candidate -> byKey[KitchenEquipment.key(candidate)]?.let { return it } }
    return CatalogMatching.bestMatch(name, existing) ?: name
}

/** What saving a recipe with [categoryName] and [equipment] would create, as it does not exist yet. */
data class NewLabels(val category: String?, val equipment: List<String>) {
    val isEmpty: Boolean get() = category == null && equipment.isEmpty()
}

fun newLabels(categoryName: String?, equipment: List<String>, known: KnownLabels): NewLabels {
    val categoryKeys = known.categories.map { KitchenEquipment.key(it) }.toSet()
    val equipmentKeys = known.equipment.map { KitchenEquipment.key(it) }.toSet()
    return NewLabels(
        category = categoryName?.trim()?.takeIf { it.isNotEmpty() && KitchenEquipment.key(it) !in categoryKeys },
        equipment = equipment.map { it.trim() }.filter { it.isNotEmpty() && KitchenEquipment.key(it) !in equipmentKeys }.distinct()
    )
}
