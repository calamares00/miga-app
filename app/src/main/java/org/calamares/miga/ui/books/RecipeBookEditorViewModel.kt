package org.calamares.miga.ui.books

import org.calamares.miga.L10n
import org.calamares.miga.R
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import org.calamares.miga.data.model.BookDetails
import org.calamares.miga.data.model.RecipeBook
import org.calamares.miga.data.model.RecipeBookDraft
import org.calamares.miga.data.model.SyncConnection
import org.calamares.miga.data.repository.RecipeBookNotEmptyException
import org.calamares.miga.data.repository.RecipeRepository
import org.calamares.miga.data.sync.SyncEngine
import org.calamares.miga.data.sync.SyncOutcome
import org.calamares.miga.ui.navigation.Destinations
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private data class BookSnapshot(val name: String, val coverPhotoUri: String?, val details: BookDetails)

class RecipeBookEditorViewModel(
    private val repository: RecipeRepository,
    private val bookId: Long
) : ViewModel() {

    private val syncEngine = SyncEngine(repository)

    val isEditing: Boolean = bookId != Destinations.NEW_BOOK_ID

    var isLoading by mutableStateOf(isEditing)
        private set
    var isSaving by mutableStateOf(false)
        private set
    var nameError by mutableStateOf(false)

    var name by mutableStateOf("")
    var coverPhotoUri by mutableStateOf<String?>(null)
    /** A few words about the book (see RecipeBookEntity.description). */
    var description by mutableStateOf("")
    /** Whose recipes they are. */
    var author by mutableStateOf("")
    /** Colour and emoji of the cover without a photo (see BookColor); null for the automatic ones. */
    var coverColor by mutableStateOf<String?>(null)
    var coverEmoji by mutableStateOf<String?>(null)
    /** Photos of the book's recipes, to take the cover from one of them. */
    var recipePhotos by mutableStateOf<List<String>>(emptyList())
        private set
    var isDeleting by mutableStateOf(false)
        private set
    var deleteError by mutableStateOf<String?>(null)
    /** Book installed from a pack (see RecipeBook.isPack): read-only, no Save, only uninstall. */
    var isPack by mutableStateOf(false)
        private set
    /** Synced book the server's admin locked (see RecipeBook.readOnly): no Save, only leave or stop syncing. */
    var isReadOnly by mutableStateOf(false)
        private set
    /** Its name and details cannot be changed here. */
    val isLocked: Boolean get() = isPack || isReadOnly

    /**
     * Sync connection this book belongs to; null for a local book. Unlike a pack it stays fully
     * editable.
     */
    var syncConnectionId by mutableStateOf<Long?>(null)
        private set
    val availableSyncConnections: StateFlow<List<SyncConnection>> = repository.sync.observeSyncConnections()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    var isSyncingNow by mutableStateOf(false)
        private set
    var syncNowError by mutableStateOf<String?>(null)

    private var initialSnapshot: BookSnapshot? = null

    init {
        if (isEditing) {
            viewModelScope.launch {
                repository.books.observeRecipeBook(bookId).first()?.let { book ->
                    load(book)
                    isPack = book.isPack
                    isReadOnly = book.readOnly
                    syncConnectionId = book.syncConnectionId
                }
                recipePhotos = repository.getRecipesForBookOnce(bookId).flatMap { recipe -> recipe.photos.map { it.uri } }.distinct()
                isLoading = false
                initialSnapshot = snapshot()
            }
        } else {
            initialSnapshot = snapshot()
        }
    }

    /**
     * Checked when leaving the editor (back button or cancel icon) to warn before losing changes.
     */
    fun hasUnsavedChanges(): Boolean = initialSnapshot?.let { it != snapshot() } ?: false

    private fun details() = BookDetails(description, author, coverColor, coverEmoji)

    private fun snapshot() = BookSnapshot(name, coverPhotoUri, details())

    private fun load(book: RecipeBook) {
        name = book.name
        coverPhotoUri = book.coverPhotoUri
        description = book.description
        author = book.author
        coverColor = book.coverColor
        coverEmoji = book.coverEmoji
    }

    fun save(onSaved: () -> Unit) {
        if (isLocked) return
        if (name.isBlank()) {
            nameError = true
            return
        }
        viewModelScope.launch {
            isSaving = true
            repository.books.saveRecipeBook(
                details().cleaned().let { details ->
                    RecipeBookDraft(
                        id = if (isEditing) bookId else 0L, name = name, coverPhotoUri = coverPhotoUri,
                        description = details.description, author = details.author,
                        coverColor = details.coverColor, coverEmoji = details.coverEmoji
                    )
                }
            )
            isSaving = false
            onSaved()
        }
    }

    fun delete(onDeleted: () -> Unit) {
        if (!isEditing) return
        viewModelScope.launch {
            isDeleting = true
            // "Undo" is offered for a while by the books screen (see PendingDeletions).
            // A synced book leaves this device with its recipes (it stays on the server).
            val synced = !isPack && syncConnectionId != null
            val count = if (isPack || synced) 0 else repository.books.countRecipes(bookId)
            isDeleting = false
            if (count > 0) {
                deleteError = if (count == 1) L10n.str(R.string.book_not_empty_one)
                else L10n.str(R.string.book_not_empty_many, count)
                return@launch
            }
            repository.books.deleteRecipeBooksWithUndo(
                ids = if (isPack || synced) emptySet() else setOf(bookId),
                packIds = if (isPack) setOf(bookId) else emptySet(),
                message = L10n.str(if (synced) R.string.book_removed_from_device else R.string.book_deleted),
                syncedIds = if (synced) setOf(bookId) else emptySet()
            )
            onDeleted()
        }
    }

    /**
     * Links this book to a connection so it syncs (read-write) with the other devices on the same
     * namespace.
     */
    fun linkToSyncConnection(connectionId: Long) {
        if (!isEditing || isPack) return
        viewModelScope.launch {
            repository.sync.linkBookToSyncConnection(bookId, connectionId)
            syncConnectionId = connectionId
        }
    }

    /** Stops syncing: the book becomes local and nothing is deleted locally or on the server. */
    fun unlinkFromSyncConnection() {
        if (!isEditing) return
        viewModelScope.launch {
            repository.sync.unlinkBookFromSyncConnection(bookId)
            syncConnectionId = null
            // A local book is the user's own again: editable.
            isReadOnly = false
        }
    }

    fun syncNow(context: Context) {
        val connectionId = syncConnectionId ?: return
        viewModelScope.launch {
            isSyncingNow = true
            syncNowError = null
            repository.sync.resetSyncCursor(connectionId) // manual repair: download everything again to recover lost photos
            // A locked book only downloads: the server refuses its changes.
            if (!isReadOnly) repository.sync.enqueueFullBookResync(bookId, connectionId)
            when (val outcome = syncEngine.syncConnection(context, connectionId)) {
                is SyncOutcome.Error -> syncNowError = outcome.reason
                is SyncOutcome.Success -> repository.books.observeRecipeBook(bookId).first()?.let { book ->
                    load(book)
                    initialSnapshot = snapshot()
                }
            }
            isSyncingNow = false
        }
    }
}
