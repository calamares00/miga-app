package org.calamares.miga.ui.online

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.data.model.Recipe
import org.calamares.miga.data.repository.CachedOnlineRecipe
import org.calamares.miga.data.repository.RecipeRepository
import org.calamares.miga.data.sync.OnlineOpenResult
import org.calamares.miga.data.sync.OnlineRecipes
import org.calamares.miga.data.sync.toRecipe

/** How an online recipe page stands. */
sealed interface OnlineRecipeStatus {
    data object Loading : OnlineRecipeStatus

    /** On screen; [fromCache] when the server could not be reached and this phone's copy is shown. */
    data class Ready(val fromCache: Boolean) : OnlineRecipeStatus

    data class Failed(val reason: String, val offline: Boolean) : OnlineRecipeStatus

    /** No longer on the server. */
    data object Gone : OnlineRecipeStatus
}

/**
 * A recipe of an online book for the recipe page (see RecipeDetailViewModel): fetched from the
 * server (or this phone's copy without a connection) and shown as a [Recipe], read-only, with the
 * user's own favourite and rating.
 */
class OnlineRecipeSource(
    private val repository: RecipeRepository,
    val bookId: Long,
    val uid: String,
    context: Context
) {
    private val recipes = OnlineRecipes(repository, context)
    private val loaded = MutableStateFlow<CachedOnlineRecipe?>(null)
    private val bookName = MutableStateFlow("")

    private val _status = MutableStateFlow<OnlineRecipeStatus>(OnlineRecipeStatus.Loading)
    val status: StateFlow<OnlineRecipeStatus> = _status.asStateFlow()

    val recipe: Flow<Recipe?> = combine(loaded, bookName, repository.online.observeMark(uid)) { cached, name, mark ->
        cached?.dto?.toRecipe(bookId, name, cached.photos, mark?.isFavorite == true, mark?.rating)
    }

    /** "Download to use offline" is on. */
    val pinned: Flow<Boolean> = repository.online.observePinned(uid)

    suspend fun load() {
        _status.value = OnlineRecipeStatus.Loading
        val book = repository.books.getRecipeBookOnce(bookId)
        bookName.value = book?.name.orEmpty()
        val connection = book?.syncConnectionId?.let { repository.sync.getSyncConnectionOnce(it) }
        if (connection == null) {
            _status.value = OnlineRecipeStatus.Failed(L10n.str(R.string.connection_not_found), offline = false)
            return
        }
        _status.value = when (val result = recipes.open(connection, uid)) {
            is OnlineOpenResult.Fresh -> {
                loaded.value = result.recipe
                OnlineRecipeStatus.Ready(fromCache = false)
            }
            is OnlineOpenResult.Cached -> {
                loaded.value = result.recipe
                OnlineRecipeStatus.Ready(fromCache = true)
            }
            OnlineOpenResult.Gone -> OnlineRecipeStatus.Gone
            is OnlineOpenResult.Failed -> OnlineRecipeStatus.Failed(result.reason, result.offline)
        }
    }

    suspend fun setFavorite(favorite: Boolean) {
        val dto = loaded.value?.dto ?: return
        repository.online.setFavorite(repository.online.summaryOf(dto), favorite)
    }

    suspend fun setRating(rating: Int?) {
        val dto = loaded.value?.dto ?: return
        repository.online.setRating(repository.online.summaryOf(dto), rating)
    }

    suspend fun setPinned(pinned: Boolean) {
        if (loaded.value != null) repository.online.setPinned(uid, pinned)
    }
}
