package org.calamares.miga.data.sync

import kotlinx.serialization.Serializable
import org.calamares.miga.data.allergens.Allergen
import org.calamares.miga.data.model.Difficulty
import org.calamares.miga.data.model.HealthColorLevel
import org.calamares.miga.data.model.HealthFingerprint
import org.calamares.miga.data.model.HealthRating
import org.calamares.miga.data.model.Ingredient
import org.calamares.miga.data.model.IngredientGroup
import org.calamares.miga.data.model.NutritionInfo
import org.calamares.miga.data.model.Recipe
import org.calamares.miga.data.model.RecipeOrigin
import org.calamares.miga.data.model.RecipePhoto
import org.calamares.miga.data.model.RecipeSummary
import org.calamares.miga.data.model.StepGroup

/** A photo of an online recipe stored on this phone: [uri] is a local file. */
@Serializable
data class OnlineCachedPhoto(val uid: String, val isCover: Boolean, val position: Int, val uri: String)

/**
 * The id an online recipe takes on screen. It has no row in the recipes table, so it gets a
 * negative id, stable for its uid, that can never match a local recipe.
 */
fun onlineRecipeId(uid: String): Long = -1L - (uid.hashCode().toLong() and 0x7fffffffL)

/**
 * The server's recipe as the app's [Recipe], mapped as the sync applies it locally (see
 * SyncRepository.applyRemoteRecipeUpsert): the analyses come with a fingerprint of these
 * ingredients and steps, so they count as current. [bookId] is the online book's local row.
 */
fun OnlineRecipeDto.toRecipe(
    bookId: Long,
    bookName: String,
    photos: List<OnlineCachedPhoto>,
    isFavorite: Boolean = false,
    rating: Int? = null
): Recipe {
    val dto = recipe
    val ingredientGroups = dto.ingredientGroups.map { group ->
        IngredientGroup(group.name, group.ingredients.map { Ingredient(it.name.trim(), it.quantity, it.unit?.trim()?.takeIf { unit -> unit.isNotBlank() }, it.optional) })
    }
    val stepGroups = dto.stepGroups.map { group -> StepGroup(group.name, group.instructions.map { it.trim() }) }
    val fingerprint = HealthFingerprint.compute(ingredientGroups, stepGroups)
    return Recipe(
        id = onlineRecipeId(dto.uid),
        uid = dto.uid,
        recipeBookId = bookId,
        recipeBookName = bookName,
        name = dto.name.trim(),
        categoryId = null,
        categoryName = dto.categoryName?.takeIf { it.isNotBlank() },
        difficulty = Difficulty.parse(dto.difficulty),
        prepTimeMinutes = dto.prepTimeMinutes,
        cookTimeMinutes = dto.cookTimeMinutes,
        servings = dto.servings,
        notes = dto.notes,
        source = dto.source,
        isFavorite = isFavorite,
        timesCooked = 0,
        createdAt = dto.createdAt ?: 0L, // not known: an older server
        updatedAt = dto.updatedAt,
        editedAt = dto.editedAt,
        publishedAt = dto.publishedAt,
        photos = photos.sortedWith(compareByDescending<OnlineCachedPhoto> { it.isCover }.thenBy { it.position })
            .map { RecipePhoto(it.uri, it.isCover, it.uid) },
        ingredientGroups = ingredientGroups,
        stepGroups = stepGroups,
        tags = dto.tags.filter { it.isNotBlank() },
        utensils = dto.utensils.filter { it.isNotBlank() },
        healthRating = dto.health?.let {
            HealthRating(healthColor(it.colorLevel) ?: HealthColorLevel.YELLOW, it.description, fingerprint, it.analyzedAt)
        },
        nutritionInfo = dto.nutrition?.let {
            NutritionInfo(it.caloriesPerServing, it.proteinGrams, it.carbsGrams, it.fatGrams, fingerprint, it.analyzedAt)
        },
        rating = rating,
        origin = dto.origin,
        originCountry = RecipeOrigin.normalizeCountry(dto.originCountry),
        tips = dto.tips,
        faq = dto.faq
    )
}

/**
 * A row of an online list as the app's [RecipeSummary], for the same cards as a book. [photoUrl]
 * is the full address of its thumbnail; [warnAbout] the user's allergens to warn about on the card.
 */
fun OnlineRecipeSummaryDto.toSummary(photoUrl: String?, isFavorite: Boolean, warnAbout: Set<Allergen>): RecipeSummary {
    val present = (allergens + mayContain).mapNotNull { code -> Allergen.entries.firstOrNull { it.name == code } }.toSet()
    return RecipeSummary(
        id = onlineRecipeId(uid),
        name = name,
        categoryName = categoryName,
        coverPhotoUri = photoUrl,
        difficulty = Difficulty.parse(difficulty),
        totalTimeMinutes = totalTimeMinutes ?: if (prepTimeMinutes == null && cookTimeMinutes == null) null else (prepTimeMinutes ?: 0) + (cookTimeMinutes ?: 0),
        isFavorite = isFavorite,
        timesCooked = 0,
        tags = tags,
        utensils = emptyList(),
        createdAt = createdAt ?: updatedAt,
        prepTimeMinutes = prepTimeMinutes,
        originCountry = RecipeOrigin.normalizeCountry(originCountry),
        warnAllergens = Allergen.entries.filter { it in warnAbout && it in present }
    )
}

/** The summary of a whole recipe, kept with a favourite so it can be listed without a connection. */
fun OnlineRecipeDto.toSummaryDto(): OnlineRecipeSummaryDto {
    val cover = photos.filter { it.deletedAt == null }.let { live -> live.firstOrNull { it.isCover } ?: live.minByOrNull { it.position } }
    val total = if (recipe.prepTimeMinutes == null && recipe.cookTimeMinutes == null) null else (recipe.prepTimeMinutes ?: 0) + (recipe.cookTimeMinutes ?: 0)
    return OnlineRecipeSummaryDto(
        uid = recipe.uid,
        bookUid = recipe.bookUid,
        name = recipe.name,
        categoryName = recipe.categoryName,
        difficulty = recipe.difficulty,
        prepTimeMinutes = recipe.prepTimeMinutes,
        cookTimeMinutes = recipe.cookTimeMinutes,
        totalTimeMinutes = total,
        servings = recipe.servings,
        origin = recipe.origin,
        originCountry = recipe.originCountry,
        tags = recipe.tags,
        healthColor = recipe.health?.colorLevel,
        caloriesPerServing = recipe.nutrition?.caloriesPerServing,
        coverPhotoUid = cover?.uid,
        coverPhotoVersion = cover?.updatedAt,
        photoCount = photos.count { it.deletedAt == null },
        createdAt = recipe.createdAt,
        editedAt = recipe.editedAt,
        publishedAt = recipe.publishedAt,
        updatedAt = recipe.updatedAt,
        revision = recipe.revision
    )
}

private fun healthColor(value: String?): HealthColorLevel? =
    HealthColorLevel.entries.firstOrNull { it.name == value?.uppercase() }
