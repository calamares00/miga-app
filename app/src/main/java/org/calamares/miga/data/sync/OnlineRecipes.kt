package org.calamares.miga.data.sync

import android.content.Context
import kotlinx.coroutines.withContext
import org.calamares.miga.data.model.SyncConnection
import org.calamares.miga.data.repository.CachedOnlineRecipe
import org.calamares.miga.data.repository.RecipeRepository
import org.calamares.miga.data.support.AppDispatchers
import java.io.File

/** What opening an online recipe gave. */
sealed interface OnlineOpenResult {
    /** From the server, now also kept on this phone. */
    data class Fresh(val recipe: CachedOnlineRecipe) : OnlineOpenResult

    /** The server could not be reached: the copy kept on this phone. */
    data class Cached(val recipe: CachedOnlineRecipe, val reason: String) : OnlineOpenResult

    /** Not on the server any more (nor kept here). */
    data object Gone : OnlineOpenResult

    data class Failed(val reason: String, val offline: Boolean) : OnlineOpenResult
}

/**
 * Opens recipes of online books: asks the server for the recipe, stores its photos (the size for a
 * recipe page) as files so sharing, PDFs, cooking mode and "Save to my book" work as for any
 * recipe, and keeps it for when there is no connection (see OnlineBooksRepository.store).
 */
class OnlineRecipes(private val repository: RecipeRepository, context: Context) {

    private val appContext = context.applicationContext

    suspend fun open(connection: SyncConnection, uid: String): OnlineOpenResult {
        val cached = repository.online.cached(uid)
        return when (val result = SyncClient.fetchOnlineRecipe(connection, uid)) {
            is OnlineResult.Success -> {
                val photos = storePhotos(connection, result.value, cached)
                repository.online.store(connection.id, result.value, photos)
                OnlineOpenResult.Fresh(repository.online.cached(uid) ?: CachedOnlineRecipe(result.value, photos, false, System.currentTimeMillis()))
            }
            OnlineResult.NotFound -> {
                repository.online.forgetIfNotPinned(uid)
                repository.online.cached(uid)?.let { OnlineOpenResult.Cached(it, "") } ?: OnlineOpenResult.Gone
            }
            is OnlineResult.Error -> if (cached != null) {
                repository.online.touch(uid)
                OnlineOpenResult.Cached(cached, result.reason)
            } else {
                OnlineOpenResult.Failed(result.reason, result.offline)
            }
        }
    }

    /**
     * The recipe's live photos as files: the ones already kept (same photo, same version) are
     * reused, the others downloaded. A photo that fails keeps its older file, if any.
     */
    private suspend fun storePhotos(connection: SyncConnection, dto: OnlineRecipeDto, cached: CachedOnlineRecipe?): List<OnlineCachedPhoto> {
        val previous = cached?.photos.orEmpty().associateBy { it.uid }
        val dir = withContext(AppDispatchers.io) { File(appContext.filesDir, PHOTO_DIR).apply { mkdirs() } }
        return dto.photos.filter { it.deletedAt == null }.sortedBy { it.position }.mapNotNull { photo ->
            val file = File(dir, "${safe(photo.uid)}_${photo.updatedAt}.jpg")
            val uri = "file://${file.absolutePath}"
            val exists = withContext(AppDispatchers.io) { file.isFile && file.length() > 0 }
            if (exists) return@mapNotNull OnlineCachedPhoto(photo.uid, photo.isCover, photo.position, uri)
            when (val download = SyncClient.downloadOnlinePhoto(connection, dto.recipe.uid, photo.uid, OnlinePhotoSize.FULL, photo.updatedAt)) {
                is PhotoDownloadResult.Success -> withContext(AppDispatchers.io) {
                    runCatching { file.writeBytes(download.bytes) }.getOrNull()?.let { OnlineCachedPhoto(photo.uid, photo.isCover, photo.position, uri) }
                }
                else -> previous[photo.uid]?.copy(isCover = photo.isCover, position = photo.position)
            }
        }
    }

    private fun safe(uid: String): String = uid.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.ifEmpty { "photo" }

    companion object {
        /** Under filesDir: the photos of the online recipes kept on this phone. */
        const val PHOTO_DIR = "online-photos"
    }
}
