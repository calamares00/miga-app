package org.calamares.miga.data.model

/** Editable recipe used by the editor and by every save operation. */
data class RecipeDraft(
    val id: Long = 0L,
    /** Only set on import, to keep the uid of the exported recipe; null generates a new one. */
    val uid: String? = null,
    val recipeBookId: Long,
    val name: String,
    val categoryName: String?,
    val difficulty: Difficulty,
    val prepTimeMinutes: Int?,
    val cookTimeMinutes: Int?,
    val servings: Int,
    val notes: String,
    val source: String,
    val isFavorite: Boolean,
    val photos: List<RecipePhoto>,
    val ingredientGroups: List<IngredientGroup>,
    val stepGroups: List<StepGroup>,
    val tagNames: List<String>,
    val utensilNames: List<String>,
    /** See Recipe.origin. */
    val origin: String? = null,
    val originCountry: String? = null,
    /** Only set by imports of shared books and recipes; editing keeps the stored value. */
    val sharedBy: String? = null,
    /** See Recipe.tips. */
    val tips: List<RecipeTip> = emptyList(),
    val faq: List<RecipeFaq> = emptyList(),
    /** See RecipeEntity.publishedAt; without one, a saved recipe keeps its own. */
    val publishedAt: Long? = null,
    /** Only set by a restored backup, for a new recipe; null takes the time of saving (and no edit). */
    val createdAt: Long? = null,
    val editedAt: Long? = null
)

/**
 * Whether saving [other] over this would change what the user reads of the recipe: what
 * RecipeEntity.editedAt goes by, as the server does. Photos and the favourite do not count.
 */
fun RecipeDraft.hasSameContent(other: RecipeDraft): Boolean = contentOnly() == other.contentOnly()

private fun RecipeDraft.contentOnly() = copy(
    id = 0L, uid = null, recipeBookId = 0L, isFavorite = false, photos = emptyList(), sharedBy = null,
    publishedAt = null, createdAt = null, editedAt = null,
    name = name.trim(),
    categoryName = categoryName?.trim()?.ifEmpty { null },
    origin = origin?.trim()?.ifEmpty { null },
    originCountry = RecipeOrigin.normalizeCountry(originCountry),
    // Empty groups are not stored.
    ingredientGroups = ingredientGroups.filter { it.ingredients.isNotEmpty() }.map { group ->
        group.copy(ingredients = group.ingredients.map { it.copy(name = it.name.trim(), unit = it.unit?.trim()?.ifEmpty { null }) })
    },
    stepGroups = stepGroups.filter { it.instructions.isNotEmpty() }.map { group -> group.copy(instructions = group.instructions.map { it.trim() }) },
    tagNames = tagNames.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted(),
    utensilNames = utensilNames.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
)

fun Recipe.toDraft() = RecipeDraft(
    id = id,
    uid = uid,
    recipeBookId = recipeBookId,
    name = name,
    categoryName = categoryName,
    difficulty = difficulty,
    prepTimeMinutes = prepTimeMinutes,
    cookTimeMinutes = cookTimeMinutes,
    servings = servings,
    notes = notes,
    source = source,
    isFavorite = isFavorite,
    photos = photos,
    ingredientGroups = ingredientGroups,
    stepGroups = stepGroups,
    tagNames = tags,
    utensilNames = utensils,
    origin = origin,
    originCountry = originCountry,
    tips = tips,
    faq = faq,
    publishedAt = publishedAt
)

fun emptyRecipeDraft(recipeBookId: Long) = RecipeDraft(
    id = 0L,
    recipeBookId = recipeBookId,
    name = "",
    categoryName = null,
    difficulty = Difficulty.MEDIUM,
    prepTimeMinutes = null,
    cookTimeMinutes = null,
    servings = 4,
    notes = "",
    source = "",
    isFavorite = false,
    photos = emptyList(),
    ingredientGroups = listOf(IngredientGroup(name = null, ingredients = emptyList())),
    stepGroups = listOf(StepGroup(name = null, instructions = emptyList())),
    tagNames = emptyList(),
    utensilNames = emptyList()
)
