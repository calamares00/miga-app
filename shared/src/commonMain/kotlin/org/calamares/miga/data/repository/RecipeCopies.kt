package org.calamares.miga.data.repository

import org.calamares.miga.data.local.AppFiles
import org.calamares.miga.data.local.savePhoto
import kotlinx.coroutines.withContext
import org.calamares.miga.data.model.Recipe
import org.calamares.miga.data.model.RecipePhoto
import org.calamares.miga.data.model.toDraft
import org.calamares.miga.data.support.AppDispatchers

/**
 * Copies [recipe] into [targetBookId] as a new recipe with its own photo copies, so deleting one
 * never leaves the other without a photo. Also how a pack recipe is taken into one's own book.
 */
suspend fun RecipeRepository.copyRecipeToBook(recipe: Recipe, targetBookId: Long): Long {
    val photos = withContext(AppDispatchers.io) {
        recipe.photos.mapNotNull { photo ->
            AppFiles.read(photo.uri)
                ?.let { bytes -> AppFiles.savePhoto(bytes) }
                ?.let { RecipePhoto(it, photo.isCover) }
        }
    }
    return saveRecipe(recipe.toDraft().copy(id = 0L, uid = null, recipeBookId = targetBookId, photos = photos))
}
