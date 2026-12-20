package org.calamares.miga.data.sync

import android.content.Context
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.data.repository.RecipeRepository

/** Result of a [ServerBookActions] action: done, or why not (shown to the user). */
sealed interface ServerBookActionResult {
    data object Done : ServerBookActionResult
    data class Failed(val reason: String) : ServerBookActionResult
}

/**
 * One server book at a time, from the library or the online book screen: download it ("On the
 * phone"), keep it on the server ("Online"), add one the phone does not have, or take an online
 * book off the library. The same steps the server books screen (ServerBooksViewModel) takes for a
 * whole selection: pending changes go up first, then the server is told which books this phone
 * follows (online books are never followed), then the phone changes.
 */
class ServerBookActions(private val repository: RecipeRepository) {

    private val engine = SyncEngine(repository)

    /** Downloads [bookUid] (an online book of the library, or one the phone does not have yet). */
    suspend fun download(context: Context, connectionId: Long, bookUid: String): ServerBookActionResult {
        val connection = repository.sync.getSyncConnectionOnce(connectionId) ?: return failed(null)
        val catalog = when (val result = SyncClient.fetchBookCatalog(connection)) {
            is BookCatalogResult.Success -> result.catalog
            is BookCatalogResult.Error -> return failed(result.reason)
            BookCatalogResult.Unsupported -> return failed(L10n.str(R.string.server_books_unsupported))
        }
        val followed = catalog.books.filter { it.followed }.map { it.uid }.toSet() + bookUid
        val selection = SyncClient.putBookSelection(connection, followed, catalog.followNewBooks)
        if (selection !is BookCatalogResult.Success) return failed((selection as? BookCatalogResult.Error)?.reason)
        // An online book stops being online first, so the download is kept.
        repository.sync.syncedBooks(connectionId)[bookUid]?.let { repository.online.switchToDownloaded(it) }
        val failedCount = engine.downloadBooks(context, connectionId, listOf(bookUid))
        OnlineBookPrefs.markOffered(context, connectionId, listOf(bookUid))
        return if (failedCount > 0) failed(L10n.plural(R.plurals.server_books_some_failed, failedCount)) else ServerBookActionResult.Done
    }

    /**
     * Keeps [bookUid] on the server: a downloaded book uploads its pending changes, stops being
     * followed and gives back its recipes and photos; a book the phone does not have is added
     * online.
     */
    suspend fun keepOnline(context: Context, connectionId: Long, bookUid: String): ServerBookActionResult {
        val downloaded = repository.sync.syncedBooks(connectionId)[bookUid]
            ?.let { repository.books.getRecipeBookOnce(it) }?.isOnline == false
        if (downloaded) {
            val pushed = engine.syncConnection(context, connectionId)
            if (pushed is SyncOutcome.Error) return failed(pushed.reason)
        }
        val connection = repository.sync.getSyncConnectionOnce(connectionId) ?: return failed(null)
        val catalog = when (val result = SyncClient.fetchBookCatalog(connection)) {
            is BookCatalogResult.Success -> result.catalog
            is BookCatalogResult.Error -> return failed(result.reason)
            BookCatalogResult.Unsupported -> return failed(L10n.str(R.string.server_books_unsupported))
        }
        val dto = catalog.books.firstOrNull { it.uid == bookUid } ?: return failed(null)
        if (dto.followed) {
            val followed = catalog.books.filter { it.followed }.map { it.uid }.toSet() - bookUid
            val selection = SyncClient.putBookSelection(connection, followed, catalog.followNewBooks)
            if (selection !is BookCatalogResult.Success) return failed((selection as? BookCatalogResult.Error)?.reason)
        }
        engine.addOnlineBook(context, connectionId, dto)
        OnlineBookPrefs.markOffered(context, connectionId, listOf(bookUid))
        return ServerBookActionResult.Done
    }

    /** Takes an online book off the library (it stays on the server; nothing is followed). */
    suspend fun removeOnline(bookId: Long) = repository.online.removeOnlineBook(bookId)

    private fun failed(reason: String?) = ServerBookActionResult.Failed(reason ?: L10n.str(R.string.unknown_error))
}
