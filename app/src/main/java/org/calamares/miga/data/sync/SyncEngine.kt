package org.calamares.miga.data.sync

import org.calamares.miga.L10n
import org.calamares.miga.R
import android.content.Context
import org.calamares.miga.data.local.PhotoStorage
import org.calamares.miga.data.local.entity.PendingSyncChangeEntity
import org.calamares.miga.data.local.entity.SyncChangeType
import org.calamares.miga.data.local.entity.SyncEntityType
import org.calamares.miga.data.model.SyncConnection
import org.calamares.miga.data.repository.RecipeRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface SyncOutcome {
    data class Success(val pulled: Int, val pushed: Int) : SyncOutcome
    data class Error(val reason: String) : SyncOutcome
}

/**
 * Runs the sync of one connection.
 *
 * It first downloads the server changes since the last known revision, applying last-write-wins by
 * `updatedAt` (see [RecipeRepository.sync.applyRemoteBookUpsert] and
 * [RecipeRepository.sync.applyRemoteRecipeUpsert]). Book upserts are applied before recipes and book
 * deletions after them, so the foreign key on `recipes.recipeBookId` always holds. Photos and book
 * covers are applied after recipes, so their recipe already exists locally.
 *
 * Then it uploads the outbox of pending local changes, resolving any 409 with the server copy. When
 * the connection shares the shopping list ([SyncConnection.syncShopping]), its items arrive in the
 * same changes response and local pending items are uploaded afterwards (see [syncShoppingList]).
 *
 * A [Context] is only needed to store or delete photo files (see [PhotoStorage]).
 */
class SyncEngine(private val repository: RecipeRepository) {

    /**
     * Only one sync at a time in the whole app: automatic triggers (on save, on open, periodic) can
     * overlap.
     */
    suspend fun syncConnection(context: Context, connectionId: Long): SyncOutcome =
        syncLock.withLock { syncConnectionLocked(context, connectionId) }

    private suspend fun syncConnectionLocked(context: Context, connectionId: Long): SyncOutcome {
        val connection = repository.sync.getSyncConnectionOnce(connectionId)
            ?: return SyncOutcome.Error(L10n.str(R.string.connection_not_found))

        // The server answers in pages (older servers send everything at once): each one is applied
        // and its cursor saved, so a sync cut half-way goes on from there.
        var pulled = 0
        var since = connection.lastSyncedRevision
        while (true) {
            val changes = when (val fetch = SyncClient.fetchChanges(connection, since)) {
                is SyncFetchResult.Error -> {
                    repository.sync.markSyncError(connectionId, fetch.reason)
                    return SyncOutcome.Error(fetch.reason)
                }
                is SyncFetchResult.Success -> fetch.changes
            }
            val failedPhotoRevisions = applyChanges(context, connection, changes)
            if (connection.syncShopping) applyRemoteShopping(changes)
            // If a photo could not be downloaded because of a transient failure the cursor does
            // not move past it, so the next sync retries it (applying changes is idempotent)
            // instead of losing it.
            val cursor = SyncCursor.next(changes.latestRevision, failedPhotoRevisions)
            repository.sync.markSyncSuccess(connectionId, cursor)
            pulled += changes.books.size + changes.recipes.size + changes.photos.size
            if (!SyncCursor.hasNextPage(changes.hasMore, since, cursor, failedPhotoRevisions)) break
            since = cursor
        }

        refreshOnlineBooks(context, connection)
        refreshIdentity(context, connection)

        var pushed = 0
        for (change in repository.sync.getPendingSyncChanges(connectionId)) {
            if (pushOne(context, connection, change)) {
                repository.sync.clearPendingSyncChange(change.id)
                pushed++
            }
        }

        if (connection.syncShopping) pushed += syncShoppingList(connection)

        return SyncOutcome.Success(pulled, pushed)
    }

    /**
     * Tells the server this device stops syncing [bookUid] (it was removed from this device). A
     * server before 1.3.0 cannot choose books: there is nothing to tell it. False to retry later.
     */
    private suspend fun unfollowOnServer(connection: SyncConnection, bookUid: String): Boolean =
        when (val current = SyncClient.fetchBookCatalog(connection)) {
            BookCatalogResult.Unsupported -> true
            is BookCatalogResult.Error -> false
            is BookCatalogResult.Success -> {
                val followed = current.catalog.books.filter { it.followed }.map { it.uid }
                if (bookUid !in followed && current.catalog.selective) {
                    true
                } else {
                    SyncClient.putBookSelection(connection, followed - bookUid, current.catalog.followNewBooks) is BookCatalogResult.Success
                }
            }
        }

    /**
     * Downloads whole books this device has just started following ([BookContentDto]): the book,
     * its recipes and photos, applied like any change. Returns how many could not be downloaded.
     */
    suspend fun downloadBooks(context: Context, connectionId: Long, bookUids: Collection<String>): Int = syncLock.withLock {
        val connection = repository.sync.getSyncConnectionOnce(connectionId) ?: return@withLock bookUids.size
        bookUids.count { uid ->
            when (val result = SyncClient.fetchBookContent(connection, uid)) {
                is BookContentResult.Success -> {
                    val content = result.content
                    // The cursor does not move: later changes of the book still arrive as usual.
                    val failedPhotos = applyChanges(context, connection, ChangesResponseDto(0, listOf(content.book), content.recipes, content.photos))
                    failedPhotos.isNotEmpty()
                }
                BookContentResult.NotFound -> false
                is BookContentResult.Error -> true
            }
        }
    }

    /**
     * Online books (miga-server 1.10.0) are not followed on the server, so the changes never bring
     * them: their rows are kept in step with the catalogue instead. A book that left the server
     * leaves the library; a new book the server wants online is added once (when this phone
     * follows new books); and downloaded books the server wants online, which nobody chose here,
     * are offered once to switch (see [OnlineBookPrefs]). Best effort: a failure waits for the
     * next sync.
     */
    private suspend fun refreshOnlineBooks(context: Context, connection: SyncConnection) {
        val catalog = (SyncClient.fetchBookCatalog(connection) as? BookCatalogResult.Success)?.catalog ?: return
        val byUid = catalog.books.associateBy { it.uid }
        repository.online.onlineBooks(connection.id).forEach { (uid, book) ->
            val dto = byUid[uid]
            if (dto == null) {
                repository.online.removeOnlineBook(book.id)
            } else if (repository.online.updateOnlineBook(book.id, dto) || (dto.hasCoverPhoto && book.coverPhotoUri == null)) {
                applyBookCoverIfPresent(context, connection, book.id, dto.toBookSyncDto())
            }
        }
        // Which books the admin locked for this phone (miga-server 1.12.0), downloaded or not.
        repository.sync.applyBookEditable(connection.id, catalog.books.associate { it.uid to it.editable })
        OnlineBookPrefs.storeCatalog(context, connection.id, catalog.books)
        val local = repository.sync.syncedBooks(connection.id)
        val known = OnlineBookPrefs.known(context, connection.id) + OnlineBookPrefs.seenInBookList(context, connection.id)
        if (catalog.followNewBooks || !catalog.selective) {
            catalog.books.filter { it.onlineByDefault && !it.followed && it.uid !in local && it.uid !in known }.forEach { dto ->
                val bookId = repository.online.addOnlineBook(connection.id, dto)
                applyBookCoverIfPresent(context, connection, bookId, dto.toBookSyncDto())
            }
        }
        OnlineBookPrefs.addKnown(context, connection.id, catalog.books.map { it.uid })
        val online = repository.online.onlineBooks(connection.id).keys
        OnlineBookPrefs.setOffers(
            context, connection.id,
            catalog.books.filter { it.onlineByDefault && it.followed && (it.autoFollowed || !catalog.selective) && it.uid in local && it.uid !in online }
                .map { it.uid }.toSet()
        )
    }

    /**
     * Keeps who this phone is on the server (miga-server 1.12.0, see [ServerIdentityPrefs]). An
     * older server has no people: nothing is asked then. Best effort, like [refreshOnlineBooks].
     */
    private suspend fun refreshIdentity(context: Context, connection: SyncConnection) {
        when (val me = SyncClient.fetchMe(connection)) {
            is SyncMeResult.Success -> ServerIdentityPrefs.store(context, connection.id, me.me)
            SyncMeResult.Unsupported -> ServerIdentityPrefs.store(context, connection.id, null)
            is SyncMeResult.Error -> Unit
        }
    }

    /**
     * Puts the server book [dto] in the library as an online book (a downloaded one gives back its
     * recipes and photos, see [RecipeRepository.online]) with its cover. The caller has already
     * told the server this device does not follow it.
     */
    suspend fun addOnlineBook(context: Context, connectionId: Long, dto: ServerBookDto) = syncLock.withLock {
        val connection = repository.sync.getSyncConnectionOnce(connectionId) ?: return@withLock
        val bookId = repository.online.addOnlineBook(connectionId, dto)
        val book = repository.books.getRecipeBookOnce(bookId)
        if (dto.hasCoverPhoto && book?.coverPhotoUri == null) applyBookCoverIfPresent(context, connection, bookId, dto.toBookSyncDto())
    }

    /** Lists are applied before items: an item of a new list needs that list to exist locally. */
    private suspend fun applyRemoteShopping(changes: ChangesResponseDto) {
        repository.shopping.applyRemoteShoppingLists(changes.shoppingLists)
        repository.shopping.applyRemoteShoppingItems(changes.shoppingItems)
    }

    /**
     * Shared shopping lists. The first time after enabling it, the whole list is downloaded from
     * the server (the regular cursor has already moved past its revisions); afterwards pending
     * local changes are uploaded. A 409 is resolved with the server copy (last write wins) and a
     * network failure keeps the changes pending for the next sync. Returns how many items were
     * uploaded.
     */
    private suspend fun syncShoppingList(connection: SyncConnection): Int {
        if (!connection.shoppingPulled) {
            if (connection.lastSyncedRevision == 0L) {
                repository.shopping.markShoppingInitialPullDone(connection.id) // the regular pull already started from scratch
            } else {
                var since = 0L
                while (true) {
                    val changes = when (val full = SyncClient.fetchChanges(connection, since)) {
                        is SyncFetchResult.Error -> {
                            repository.sync.markSyncError(connection.id, full.reason)
                            return 0
                        }
                        is SyncFetchResult.Success -> full.changes
                    }
                    applyRemoteShopping(changes)
                    if (!SyncCursor.hasNextPage(changes.hasMore, since, changes.latestRevision, emptyList())) break
                    since = changes.latestRevision
                }
                repository.shopping.markShoppingInitialPullDone(connection.id)
            }
        }
        var pushed = 0
        // Lists first: an item of a new list needs the server to know that list.
        for (list in repository.shopping.getDirtyShoppingLists()) {
            val result = if (list.deletedAt != null) {
                SyncClient.deleteShoppingList(connection, list.uid, list.updatedAt)
            } else {
                SyncClient.pushShoppingList(connection, list)
            }
            when (result) {
                is SyncPushResult.Applied -> {
                    repository.shopping.markShoppingListSynced(list.uid, list.updatedAt)
                    pushed++
                }
                is SyncPushResult.Conflict -> repository.shopping.applyRemoteShoppingLists(listOf(result.serverCopy))
                is SyncPushResult.Error -> {
                    repository.sync.markSyncError(connection.id, result.reason)
                    return pushed
                }
            }
        }
        for (item in repository.shopping.getDirtyShoppingItems()) {
            val result = if (item.deletedAt != null) {
                SyncClient.deleteShoppingItem(connection, item.uid, item.updatedAt)
            } else {
                SyncClient.pushShoppingItem(connection, item)
            }
            when (result) {
                is SyncPushResult.Applied -> {
                    repository.shopping.markShoppingItemSynced(item.uid, item.updatedAt)
                    pushed++
                }
                is SyncPushResult.Conflict -> repository.shopping.applyRemoteShoppingItems(listOf(result.serverCopy))
                is SyncPushResult.Error -> {
                    repository.sync.markSyncError(connection.id, result.reason)
                    return pushed
                }
            }
        }
        return pushed
    }

    /**
     * Applies downloaded changes and returns the revisions of photos that could not be downloaded
     * because of a transient failure.
     */
    private suspend fun applyChanges(context: Context, connection: SyncConnection, changes: ChangesResponseDto): List<Long> {
        val failedPhotoRevisions = mutableListOf<Long>()
        changes.books.filter { it.deletedAt == null }.forEach { dto ->
            val bookId = repository.sync.applyRemoteBookUpsert(connection.id, dto, firstSync = connection.lastSyncedAt == null)
            if (bookId != null) applyBookCoverIfPresent(context, connection, bookId, dto)
        }
        // An "unlinked" tombstone (dto.unlinked, see SyncDtos.kt) must not delete anything locally.
        // Recipe and photo rows cascaded from an unlinked book are ignored: the book itself gets
        // its syncConnectionId cleared below, and its recipes and photos only had the link
        // inherited from that book.
        // Recipes of online books stay on the server: never stored here (see OnlineBooksRepository).
        val onlineBooks = repository.online.onlineBooks(connection.id).keys
        changes.recipes.forEach { dto ->
            when {
                dto.unlinked -> Unit
                dto.bookUid in onlineBooks -> Unit
                dto.deletedAt != null -> repository.sync.applyRemoteRecipeDeletion(dto)
                else -> {
                    repository.sync.applyRemoteRecipeUpsert(dto)
                    repository.sync.enqueueOlderCreationDate(connection.id, dto)
                }
            }
        }
        changes.photos.forEach { dto ->
            when {
                dto.unlinked -> Unit
                dto.deletedAt != null -> repository.sync.applyRemotePhotoDeletion(dto)?.let { PhotoStorage.deleteFile(it) }
                repository.sync.hasLocalPhoto(dto.uid) -> repository.sync.applyRemotePhotoMeta(dto)
                // Its recipe is not here (an online book's, for instance): it could not be stored.
                !repository.sync.hasLocalRecipe(dto.recipeUid) -> Unit
                else -> when (val download = SyncClient.downloadPhoto(connection, dto.recipeUid, dto.uid)) {
                    is PhotoDownloadResult.Success -> storeDownloadedPhoto(context, dto, download.bytes)
                    // The server knows the photo but not its bytes yet (the uploader has not sent
                    // them). It will arrive as a new change once uploaded, so the cursor does not
                    // need to wait.
                    PhotoDownloadResult.NotFound -> Unit
                    is PhotoDownloadResult.Error -> failedPhotoRevisions.add(dto.revision)
                }
            }
        }
        changes.books.filter { it.deletedAt != null }.forEach { dto ->
            if (dto.unlinked) repository.sync.applyRemoteBookUnlink(dto) else repository.sync.applyRemoteBookDeletion(dto)
        }
        return failedPhotoRevisions
    }

    /**
     * Returns true when the change is resolved (uploaded, or a conflict was applied) and can leave
     * the outbox; false when it must be retried on the next sync (network or server failure).
     */
    private suspend fun pushOne(context: Context, connection: SyncConnection, change: PendingSyncChangeEntity): Boolean {
        val entityType = runCatching { SyncEntityType.valueOf(change.entityType) }.getOrNull() ?: return true
        val changeType = runCatching { SyncChangeType.valueOf(change.changeType) }.getOrNull() ?: return true
        return when (entityType) {
            SyncEntityType.BOOK -> pushBookChange(context, connection, change.uid, changeType)
            SyncEntityType.RECIPE -> pushRecipeChange(connection, change.uid, changeType)
            SyncEntityType.PHOTO -> pushPhotoChange(context, connection, change, changeType)
        }
    }

    private suspend fun pushBookChange(context: Context, connection: SyncConnection, uid: String, changeType: SyncChangeType): Boolean =
        when (changeType) {
            SyncChangeType.UNFOLLOW -> unfollowOnServer(connection, uid)
            SyncChangeType.DATES -> true // only recipes have them
            SyncChangeType.DELETE -> when (val result = SyncClient.deleteBook(connection, uid, System.currentTimeMillis())) {
                is SyncPushResult.Applied -> true
                is SyncPushResult.Conflict -> { applyServerBookCopy(context, connection, result.serverCopy); true }
                is SyncPushResult.Error -> false
            }
            SyncChangeType.UPSERT -> {
                val dto = repository.sync.getRecipeBookSyncDtoByUid(uid)
                if (dto == null) {
                    true // No longer exists locally (deleted after the upload was queued): nothing to do
                } else {
                    when (val result = SyncClient.pushBook(connection, dto)) {
                        is SyncPushResult.Applied -> {
                            if (dto.hasCoverPhoto) pushBookCoverIfPresent(connection, uid)
                            true
                        }
                        is SyncPushResult.Conflict -> { applyServerBookCopy(context, connection, result.serverCopy); true }
                        is SyncPushResult.Error -> false
                    }
                }
            }
        }

    /**
     * Best effort: if the cover upload fails, the book text has already been uploaded and the cover
     * is not retried separately (it has no outbox row of its own).
     */
    private suspend fun pushBookCoverIfPresent(connection: SyncConnection, bookUid: String) {
        val coverUri = repository.sync.getRecipeBookCoverUri(bookUid) ?: return
        val bytes = PhotoStorage.readBytes(coverUri) ?: return
        SyncClient.uploadBookCover(connection, bookUid, bytes)
    }

    /**
     * Downloads and applies the cover of a remote book that was just created or edited, deleting
     * the previous file (if different) so it is not left orphaned.
     */
    private suspend fun applyBookCoverIfPresent(context: Context, connection: SyncConnection, bookId: Long, dto: BookSyncDto) {
        if (!dto.hasCoverPhoto) return
        val bytes = SyncClient.downloadBookCover(connection, dto.uid) ?: return
        val localUri = PhotoStorage.copyBytesToInternalStorage(context, bytes) ?: return
        val oldUri = repository.sync.applyRemoteBookCover(bookId, localUri)
        oldUri?.let { PhotoStorage.deleteFile(it) }
    }

    private suspend fun pushRecipeChange(connection: SyncConnection, uid: String, changeType: SyncChangeType): Boolean =
        when (changeType) {
            SyncChangeType.UNFOLLOW -> true // only books are followed
            SyncChangeType.DELETE -> when (val result = SyncClient.deleteRecipe(connection, uid, System.currentTimeMillis())) {
                is SyncPushResult.Applied -> true
                is SyncPushResult.Conflict -> { applyServerRecipeCopy(result.serverCopy); true }
                is SyncPushResult.Error -> false
            }
            SyncChangeType.UPSERT, SyncChangeType.DATES -> {
                val dto = repository.sync.getRecipeSyncDtoByUid(uid)
                if (dto == null) {
                    true
                } else {
                    when (val result = SyncClient.pushRecipe(connection, dto)) {
                        is SyncPushResult.Applied -> {
                            if (changeType == SyncChangeType.UPSERT) pushRecipePhotosIfPresent(connection, uid)
                            true
                        }
                        is SyncPushResult.Conflict -> { applyServerRecipeCopy(result.serverCopy); true }
                        is SyncPushResult.Error -> false
                    }
                }
            }
        }

    /**
     * Best effort, same pattern as [pushBookCoverIfPresent]: every successful recipe upload
     * re-sends its current photos. This heals photos that were never uploaded for any reason, such
     * as a book linked before [RecipeRepository.sync.linkBookToSyncConnection] queued them. A failed
     * photo is retried on the recipe's next upload.
     */
    private suspend fun pushRecipePhotosIfPresent(connection: SyncConnection, recipeUid: String) {
        repository.sync.getRecipePhotosForPush(recipeUid).forEach { (photoUid, info) ->
            val bytes = PhotoStorage.readBytes(info.uri) ?: return@forEach
            SyncClient.uploadPhoto(
                connection, recipeUid, photoUid, bytes, "image/jpeg", info.isCover, info.position, System.currentTimeMillis()
            )
        }
    }

    /**
     * For a deletion, [PendingSyncChangeEntity.parentUid] is the only way to know which recipe the
     * photo belonged to, because its local row is already gone (see [RecipeRepository.saveRecipe]).
     * For an upsert the row still exists and is read with [RecipeRepository.sync.getPhotoPushInfo].
     */
    private suspend fun pushPhotoChange(context: Context, connection: SyncConnection, change: PendingSyncChangeEntity, changeType: SyncChangeType): Boolean =
        when (changeType) {
            SyncChangeType.UNFOLLOW, SyncChangeType.DATES -> true // only of books and recipes
            SyncChangeType.DELETE -> {
                val recipeUid = change.parentUid
                if (recipeUid == null) {
                    true
                } else {
                    when (val result = SyncClient.deletePhoto(connection, recipeUid, change.uid, System.currentTimeMillis())) {
                        is SyncPushResult.Applied -> true
                        is SyncPushResult.Conflict -> { applyServerPhotoCopy(context, connection, result.serverCopy); true }
                        is SyncPushResult.Error -> false
                    }
                }
            }
            SyncChangeType.UPSERT -> {
                val info = repository.sync.getPhotoPushInfo(change.uid)
                val bytes = info?.let { PhotoStorage.readBytes(it.uri) }
                if (info == null || bytes == null) {
                    true // No longer exists locally (deleted after the upload was queued): nothing to do
                } else {
                    val result = SyncClient.uploadPhoto(
                        connection, info.recipeUid, change.uid, bytes, "image/jpeg", info.isCover, info.position, System.currentTimeMillis()
                    )
                    when (result) {
                        is SyncPushResult.Applied -> true
                        is SyncPushResult.Conflict -> { applyServerPhotoCopy(context, connection, result.serverCopy); true }
                        is SyncPushResult.Error -> false
                    }
                }
            }
        }

    /**
     * [BookSyncDto.deletedAt] tells an upsert from a tombstone. Both repository functions ignore
     * the case that is not theirs, so calling both is safe. Within a tombstone,
     * [BookSyncDto.unlinked] decides whether local content is deleted or only the sync link is cut.
     */
    private suspend fun applyServerBookCopy(context: Context, connection: SyncConnection, copy: BookSyncDto) {
        val bookId = repository.sync.applyRemoteBookUpsert(connection.id, copy)
        if (bookId != null) applyBookCoverIfPresent(context, connection, bookId, copy)
        if (copy.unlinked) repository.sync.applyRemoteBookUnlink(copy) else repository.sync.applyRemoteBookDeletion(copy)
    }

    private suspend fun applyServerRecipeCopy(copy: RecipeSyncDto) {
        repository.sync.applyRemoteRecipeUpsert(copy)
        if (!copy.unlinked) repository.sync.applyRemoteRecipeDeletion(copy)
    }

    /**
     * Like [applyServerBookCopy] and [applyServerRecipeCopy], but a conflicting photo also has to
     * be downloaded or deleted on disk, not only its metadata.
     */
    private suspend fun applyServerPhotoCopy(context: Context, connection: SyncConnection, copy: PhotoMetaDto) {
        if (copy.unlinked) {
            return
        } else if (copy.deletedAt != null) {
            repository.sync.applyRemotePhotoDeletion(copy)?.let { PhotoStorage.deleteFile(it) }
        } else if (!repository.sync.hasLocalPhoto(copy.uid)) {
            val download = SyncClient.downloadPhoto(connection, copy.recipeUid, copy.uid) as? PhotoDownloadResult.Success ?: return
            storeDownloadedPhoto(context, copy, download.bytes)
        }
    }

    /**
     * Stores a downloaded photo the phone does not have under its uid, unless the recipe already
     * has the same picture under another uid (see [RecipeRepository.sync.mergeRemotePhotoTwin]).
     */
    private suspend fun storeDownloadedPhoto(context: Context, dto: PhotoMetaDto, bytes: ByteArray) {
        if (repository.sync.mergeRemotePhotoTwin(dto, bytes)) return
        val localUri = PhotoStorage.copyBytesToInternalStorage(context, bytes) ?: return
        if (!repository.sync.applyRemotePhotoUpsert(dto, localUri)) PhotoStorage.deleteFile(localUri)
    }

    private companion object {
        val syncLock = Mutex()
    }
}

/** A catalogue entry as a book of the sync protocol, to fetch its cover like any synced book's. */
internal fun ServerBookDto.toBookSyncDto() = BookSyncDto(
    uid = uid, name = name, hasCoverPhoto = hasCoverPhoto, updatedAt = updatedAt,
    description = description, author = author, coverColor = coverColor, coverEmoji = coverEmoji, editable = editable
)