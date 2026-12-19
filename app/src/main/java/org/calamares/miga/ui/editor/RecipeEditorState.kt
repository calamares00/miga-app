package org.calamares.miga.ui.editor

import org.calamares.miga.data.model.RecipeFaq
import org.calamares.miga.data.model.RecipeTip
import org.calamares.miga.data.model.StepGroup
import org.calamares.miga.data.model.IngredientGroup
import org.calamares.miga.data.vision.FoundTipDto
import android.content.Context
import android.net.Uri
import org.calamares.miga.data.model.Difficulty
import org.calamares.miga.data.vision.RecipeVisionResultDto

/** An automatic improvement of a recipe read from the web: what changed and the texts before it. */
class WebPolish(
    val changes: List<String>,
    val name: String,
    val categoryName: String?,
    val notes: String,
    val ingredientGroups: List<IngredientGroup>,
    val stepGroups: List<StepGroup>,
    val tips: List<RecipeTip> = emptyList(),
    val faq: List<RecipeFaq> = emptyList(),
    val prepTimeMinutesText: String = "",
    val cookTimeMinutesText: String = ""
)

sealed interface VisionState {
    data object Idle : VisionState
    data object Loading : VisionState
    data object Loaded : VisionState
    /** Several recipes were found in the photos; see [DetectedRecipes]. */
    data object Choosing : VisionState
    data class Error(val reason: String) : VisionState

    /** What was imported is a cooking tip, not a recipe: offered for the tips library. */
    data class TipFound(val tip: FoundTipDto, val source: String) : VisionState
}

/**
 * More than one complete recipe found in the photos, waiting for the user to choose between one
 * recipe each or a single recipe joining them. [together] is the AI's suggestion; [sourceUris] are
 * the images sent, which the dish photo boxes refer to.
 */
data class DetectedRecipes(
    val recipes: List<RecipeVisionResultDto>,
    val together: Boolean,
    val sourceUris: List<Uri>,
    val appContext: Context
)

internal data class IngredientRowSnapshot(val name: String, val quantity: String, val unit: String)
internal data class IngredientGroupSnapshot(val name: String?, val ingredients: List<IngredientRowSnapshot>)
internal data class StepGroupSnapshot(val name: String?, val steps: List<String>)
internal data class PhotoSnapshot(val uri: String, val isCover: Boolean)

internal data class EditorSnapshot(
    val name: String,
    val categoryName: String?,
    val difficulty: Difficulty,
    val prepTimeMinutesText: String,
    val cookTimeMinutesText: String,
    val servings: Int,
    val notes: String,
    val source: String,
    val isFavorite: Boolean,
    val photos: List<PhotoSnapshot>,
    val ingredientGroups: List<IngredientGroupSnapshot>,
    val stepGroups: List<StepGroupSnapshot>,
    val tags: List<String>,
    val utensils: List<String>,
    val origin: String = "",
    val originCountry: String? = null,
    val tips: List<RecipeTip> = emptyList(),
    val faq: List<RecipeFaq> = emptyList()
)
