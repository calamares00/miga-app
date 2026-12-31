package org.calamares.miga.ui.books

import org.calamares.miga.android.BuildConfig
import org.calamares.miga.data.remote.AppUpdateClient
import org.calamares.miga.data.remote.AppInstallSource
import org.calamares.miga.data.update.TesterThanks
import org.calamares.miga.data.update.WhatsNew
import java.time.LocalDate
import kotlinx.coroutines.CompletableDeferred
import org.calamares.miga.data.repository.RecipeBookNotEmptyException
import org.calamares.miga.data.export.ShareAction
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.combine
import android.content.Context
import org.calamares.miga.data.local.PhotoStorage
import org.calamares.miga.data.model.RecipePhoto
import org.calamares.miga.data.export.SharedRecipeImportResult
import org.calamares.miga.data.export.RecipeExportDto
import org.calamares.miga.data.export.RecipeImportResult
import org.calamares.miga.data.remote.ShareLinkClient
import java.io.File
import android.net.Uri
import org.calamares.miga.data.export.FileExports
import org.calamares.miga.data.export.LibraryImportParseResult
import org.calamares.miga.data.export.RecipeExporter
import org.calamares.miga.data.export.SharedBookImportResult
import org.calamares.miga.data.share.BookFileIntents
import org.calamares.miga.data.share.IncomingBookFile
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import org.calamares.miga.R
import org.calamares.miga.L10n
import org.calamares.miga.ui.packs.PackInstaller
import org.calamares.miga.data.remote.PackEntryDto
import org.calamares.miga.crash.CrashReporter
import org.calamares.miga.data.local.SettingsRepository
import org.calamares.miga.data.model.RecipeBookSummary
import org.calamares.miga.data.model.RecipeListViewMode
import org.calamares.miga.data.update.AvailableUpdate
import org.calamares.miga.data.update.UpdateSource
import org.calamares.miga.data.repository.RecipeRepository
import org.calamares.miga.data.sync.SyncEngine
import org.calamares.miga.data.sync.SyncOutcome
import org.calamares.miga.data.sync.OnlineBookPrefs
import org.calamares.miga.data.sync.ServerBookActionResult
import org.calamares.miga.data.sync.ServerBookActions
import org.calamares.miga.data.sync.ServerBookDto
import org.calamares.miga.data.sync.ServerIdentityPrefs
import org.calamares.miga.data.sync.SyncClient
import org.calamares.miga.data.sync.SyncMeResult
import org.calamares.miga.data.model.SyncConnection
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch


class RecipeBooksViewModel(
    private val repository: RecipeRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {
    private val syncEngine = SyncEngine(repository)

    /** True when AI is switched on and at least one provider is configured, so Ideas can be offered. */
    val aiReady: StateFlow<Boolean> = combine(
        settingsRepository.observeAiEnabled(),
        settingsRepository.observeConfiguredProviders()
    ) { enabled, providers -> enabled && providers.isNotEmpty() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)
    private var autoSyncStarted = false

    /** Null until the books have loaded, so the screen does not show "no books yet" meanwhile. */
    val books: StateFlow<List<RecipeBookSummary>?> = repository.books.observeRecipeBooks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val viewMode: StateFlow<RecipeListViewMode> = settingsRepository.observeRecipeBookListViewMode()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), RecipeListViewMode.GRID)

    /** Whether the list is split into my books, server books and packs by series (stored). */
    val grouped: StateFlow<Boolean> = settingsRepository.observeRecipeBookListGrouped()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    /** Whether the tip of the day shows: switched on and not closed today. */
    val tipOfTheDayVisible: StateFlow<Boolean> = combine(
        settingsRepository.observeTipOfTheDayEnabled(),
        settingsRepository.observeTipOfTheDayClosedDay()
    ) { enabled, closedDay -> enabled && closedDay != java.time.LocalDate.now().toEpochDay() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    /** Hides the tip of the day until tomorrow. */
    fun hideTipOfTheDay() {
        viewModelScope.launch { settingsRepository.setTipOfTheDayClosedDay(java.time.LocalDate.now().toEpochDay()) }
    }

    /** Kind of book shown; kept while the books tab lives, not stored, so no book stays hidden. */
    private val _filter = MutableStateFlow(BookFilter.ALL)
    val filter: StateFlow<BookFilter> = _filter

    /** Names of the sync connections, for the subgroups of server books. */
    val connectionNames: StateFlow<Map<Long, String>> = repository.sync.observeSyncConnections()
        .map { connections -> connections.associate { it.id to it.label } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    /**
     * Books of the servers this phone does not have, as the last sync saw them ("Available on the
     * server", see OnlineBookPrefs.catalog), each with its connection.
     */
    fun availableServerBooks(context: Context): Flow<List<AvailableServerBook>> {
        val appContext = context.applicationContext
        return combine(repository.books.observeRecipeBooks(), repository.sync.observeSyncConnections()) { _, connections ->
            connections.flatMap { connection ->
                val here = repository.sync.syncedBooks(connection.id).keys
                OnlineBookPrefs.catalog(appContext, connection.id).filter { it.uid !in here }
                    .sortedBy { it.name.lowercase() }
                    .map { AvailableServerBook(connection.id, connection.label, it) }
            }
        }
    }

    private val bookActions = ServerBookActions(repository)

    /** Uids of the server books being added, downloaded or switched to online right now. */
    private val _busyServerBooks = MutableStateFlow<Set<String>>(emptySet())
    val busyServerBooks: StateFlow<Set<String>> = _busyServerBooks

    private fun runBookAction(uid: String, done: String, action: suspend () -> ServerBookActionResult) {
        if (uid in _busyServerBooks.value) return
        _busyServerBooks.update { it + uid }
        viewModelScope.launch {
            try {
                _syncMessage.value = when (val result = action()) {
                    ServerBookActionResult.Done -> done
                    is ServerBookActionResult.Failed -> L10n.str(R.string.server_books_not_saved, result.reason)
                }
            } finally {
                _busyServerBooks.update { it - uid }
            }
        }
    }

    /** "Add" a server book this phone does not have: downloaded ([online] false) or online. */
    fun addServerBook(context: Context, book: AvailableServerBook, online: Boolean) {
        val appContext = context.applicationContext
        runBookAction(book.dto.uid, L10n.str(R.string.server_book_added_x, book.dto.name)) {
            if (online) bookActions.keepOnline(appContext, book.connectionId, book.dto.uid)
            else bookActions.download(appContext, book.connectionId, book.dto.uid)
        }
    }

    /** "Download to the phone" an online book of the library. */
    fun downloadServerBook(context: Context, bookId: Long) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            val book = repository.books.getRecipeBookOnce(bookId) ?: return@launch
            val connectionId = book.syncConnectionId ?: return@launch
            clearSelection()
            runBookAction(book.uid, L10n.str(R.string.server_book_downloaded_x, book.name)) { bookActions.download(appContext, connectionId, book.uid) }
        }
    }

    /** "Keep online" a downloaded server book: its recipes and photos leave the phone. */
    fun keepServerBookOnline(context: Context, bookId: Long) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            val book = repository.books.getRecipeBookOnce(bookId) ?: return@launch
            val connectionId = book.syncConnectionId ?: return@launch
            clearSelection()
            runBookAction(book.uid, L10n.str(R.string.server_book_online_x, book.name)) { bookActions.keepOnline(appContext, connectionId, book.uid) }
        }
    }

    /** Space a downloaded book takes on this phone (what keeping it online frees). */
    suspend fun localBytes(bookId: Long): Long = repository.online.localBytes(bookId)

    /** Connections already answered in this session ("What's your name?"), not asked again. */
    private val answeredPerson = MutableStateFlow<Set<Long>>(emptySet())

    /**
     * The connection to ask "What's your name?" for, once (see ServerIdentityPrefs): its server
     * knows people (miga-server 1.12.0) and nobody asked here yet. Checked after every sync.
     */
    fun personPrompt(context: Context): Flow<SyncConnection?> {
        val appContext = context.applicationContext
        return combine(repository.sync.observeSyncConnections(), answeredPerson) { connections, answered ->
            connections.firstOrNull { it.id !in answered && ServerIdentityPrefs.shouldAsk(appContext, it.id) }
        }
    }

    /** "Not now": the name is not asked again for [connection] (it can be set from the server settings). */
    fun skipPersonName(context: Context, connection: SyncConnection) {
        ServerIdentityPrefs.markAsked(context, connection.id)
        answeredPerson.update { it + connection.id }
    }

    fun savePersonName(context: Context, connection: SyncConnection, name: String) {
        val appContext = context.applicationContext
        answeredPerson.update { it + connection.id }
        viewModelScope.launch {
            when (val result = SyncClient.setPersonName(connection, name)) {
                is SyncMeResult.Success -> {
                    ServerIdentityPrefs.store(appContext, connection.id, result.me)
                    ServerIdentityPrefs.markAsked(appContext, connection.id)
                    _syncMessage.value = L10n.str(R.string.server_name_saved_x, result.me.person?.name ?: name.trim())
                }
                SyncMeResult.Unsupported -> ServerIdentityPrefs.markAsked(appContext, connection.id)
                // Asked again after the next sync.
                is SyncMeResult.Error -> {
                    answeredPerson.update { it - connection.id }
                    _syncMessage.value = L10n.str(R.string.couldnt_save_name_x, result.reason)
                }
            }
        }
    }

    fun setGrouped(grouped: Boolean) {
        viewModelScope.launch { settingsRepository.setRecipeBookListGrouped(grouped) }
    }

    /** Installed packs with a newer version, found when the app opens (see [checkPackUpdates]). */
    private val _packUpdates = MutableStateFlow<List<PackEntryDto>>(emptyList())
    val packUpdates: StateFlow<List<PackEntryDto>> = _packUpdates
    private var packCheckStarted = false

    /** Whether the found pack updates are being installed. */
    private val _updatingPacks = MutableStateFlow(false)
    val updatingPacks: StateFlow<Boolean> = _updatingPacks

    /**
     * Looks once per app start for newer versions of the installed packs. Versions already
     * answered with "Not now" are not announced again; a newer one is.
     */
    fun checkPackUpdates() {
        if (packCheckStarted) return
        packCheckStarted = true
        viewModelScope.launch {
            val updates = PackInstaller.findUpdates(repository, settingsRepository) ?: return@launch
            val dismissed = settingsRepository.dismissedPackUpdates()
            if (updates.any { "${it.id}:${it.latestVersion}" !in dismissed }) _packUpdates.value = updates
        }
    }

    /** Downloads and installs every found update; [onDone] gets the message to show. */
    fun installPackUpdates(context: Context, onDone: (String) -> Unit) {
        val updates = _packUpdates.value
        if (updates.isEmpty() || _updatingPacks.value) return
        _packUpdates.value = emptyList()
        _updatingPacks.value = true
        val appContext = context.applicationContext
        viewModelScope.launch {
            val failed = PackInstaller.installAll(appContext, repository, settingsRepository, updates)
            _updatingPacks.value = false
            onDone(
                if (failed.isEmpty()) L10n.plural(R.plurals.x_packs_updated, updates.size)
                else L10n.str(R.string.couldnt_install_packs_x, failed.joinToString(", "))
            )
        }
    }

    /** "Not now": these versions are not announced again (the catalogue still offers them). */
    fun dismissPackUpdates() {
        val updates = _packUpdates.value
        _packUpdates.value = emptyList()
        viewModelScope.launch {
            settingsRepository.setDismissedPackUpdates(updates.map { "${it.id}:${it.latestVersion}" }.toSet())
        }
    }

    fun setFilter(filter: BookFilter) {
        _filter.value = filter
    }

    private val _syncing = MutableStateFlow(false)
    /** True while "Sync" (server filter) is syncing every connection. */
    val syncing: StateFlow<Boolean> = _syncing

    private val _syncMessage = MutableStateFlow<String?>(null)
    /** Result of the last "Sync", shown once in a snackbar. */
    val syncMessage: StateFlow<String?> = _syncMessage

    /** Syncs every connection now, on request (the button of the server filter). */
    fun syncNow(context: Context) {
        if (_syncing.value) return
        _syncing.value = true
        val appContext = context.applicationContext
        viewModelScope.launch {
            try {
                val errors = repository.sync.observeSyncConnections().first().mapNotNull { connection ->
                    (syncEngine.syncConnection(appContext, connection.id) as? SyncOutcome.Error)?.reason
                }
                _syncMessage.value = if (errors.isEmpty()) L10n.str(R.string.sync_finished) else L10n.str(R.string.sync_failed_x, errors.first())
            } finally {
                _syncing.value = false
            }
        }
    }

    fun dismissSyncMessage() {
        _syncMessage.value = null
    }

    /** A shared book file (one or several books) waiting for the user to confirm importing it. */
    data class IncomingBookPrompt(
        val parsed: LibraryImportParseResult.Success,
        val bookName: String,
        /** Names of every book when the file holds several; just [bookName] otherwise. */
        val bookNames: List<String> = listOf(bookName),
        val recipeCount: Int,
        val alreadyHere: Boolean,
        val sharedBy: String?,
        val sharedAt: Long?
    )

    /**
     * A recipe shared alone, waiting for the user to choose its book ([existingBookName] when this
     * phone already has it: it is then updated where it is). Its photos are already copied.
     */
    data class IncomingRecipePrompt(
        val recipe: RecipeExportDto,
        val photos: List<RecipePhoto>,
        val existingBookName: String?
    )

    private val _incomingRecipe = MutableStateFlow<IncomingRecipePrompt?>(null)
    val incomingRecipe: StateFlow<IncomingRecipePrompt?> = _incomingRecipe

    private val _incomingBook = MutableStateFlow<IncomingBookPrompt?>(null)
    val incomingBook: StateFlow<IncomingBookPrompt?> = _incomingBook

    private val _importingBook = MutableStateFlow(false)
    val importingBook: StateFlow<Boolean> = _importingBook

    private val _downloadingBook = MutableStateFlow(false)
    /** True while a book link is being downloaded, before asking whether to import it. */
    val downloadingBook: StateFlow<Boolean> = _downloadingBook

    /** A Miga file opened from another app: reads it and asks before importing anything. */
    fun onIncomingFile(context: Context, event: IncomingBookFile) {
        BookFileIntents.consume()
        val appContext = context.applicationContext
        viewModelScope.launch {
            var password: CharArray? = null
            val file = when (event) {
                is IncomingBookFile.Ready -> event.file
                is IncomingBookFile.Link -> {
                    _downloadingBook.value = true
                    val dir = File(appContext.cacheDir, "incoming").apply { mkdirs() }
                    val target = File(dir, "${event.link.id}.miga")
                    val ok = try { ShareLinkClient.download(event.link, target) } finally { _downloadingBook.value = false }
                    if (!ok) {
                        _syncMessage.value = L10n.str(R.string.share_link_expired)
                        return@launch
                    }
                    password = event.link.key.toCharArray()
                    target
                }
                IncomingBookFile.Unreadable -> null
            }
            if (file == null) {
                _syncMessage.value = L10n.str(R.string.couldnt_open_file)
                return@launch
            }
            // A shared book (library format) or a single shared recipe.
            when (val result = RecipeExporter.importRecipe(appContext, Uri.fromFile(file), password)) {
                is RecipeImportResult.Collection -> {
                    val parsed = result.parsed
                    val book = parsed.dto.books.firstOrNull()
                    if (book == null) {
                        _syncMessage.value = L10n.str(R.string.shared_file_not_a_book)
                    } else {
                        _incomingBook.value = IncomingBookPrompt(
                            parsed, book.name,
                            bookNames = parsed.dto.books.map { it.name },
                            recipeCount = parsed.dto.recipes.size,
                            alreadyHere = parsed.dto.books.any { repository.books.findSharedBookId(it.uid) != null },
                            sharedBy = book.sharedBy,
                            sharedAt = book.sharedAt
                        )
                    }
                }
                is RecipeImportResult.Success -> {
                    val existing = repository.books.findRecipeStateByUid(result.recipe.uid)?.takeIf { !it.inLockedBook }
                    _incomingRecipe.value = IncomingRecipePrompt(
                        result.recipe, result.photos,
                        existingBookName = existing?.let { repository.books.recipeBookName(it.bookId) }
                    )
                }
                is RecipeImportResult.Error -> _syncMessage.value = result.reason
            }
        }
    }

    fun importIncomingBook(context: Context) {
        val prompt = _incomingBook.value ?: return
        _incomingBook.value = null
        val appContext = context.applicationContext
        _importingBook.value = true
        viewModelScope.launch {
            try {
                _syncMessage.value = when (val result = RecipeExporter.importSharedBook(appContext, prompt.parsed, repository)) {
                    is SharedBookImportResult.Success ->
                        if (result.bookCount > 1) L10n.plural(R.plurals.shared_books_imported_x_x_x, result.bookCount, result.bookCount, L10n.plural(R.plurals.new_recipes_n, result.added), L10n.plural(R.plurals.updated_recipes_n, result.updated))
                        else L10n.str(R.string.shared_book_imported_x_x_x, result.bookName, L10n.plural(R.plurals.new_recipes_n, result.added), L10n.plural(R.plurals.updated_recipes_n, result.updated))
                    is SharedBookImportResult.Error -> result.reason
                }
            } finally {
                _importingBook.value = false
            }
        }
    }

    fun dismissIncomingBook() {
        _incomingBook.value = null
    }

    /** Saves the shared recipe into [targetBookId], or into a new book called [newBookName]. */
    fun importIncomingRecipe(targetBookId: Long?, newBookName: String?) {
        val prompt = _incomingRecipe.value ?: return
        _incomingRecipe.value = null
        _importingBook.value = true
        viewModelScope.launch {
            try {
                _syncMessage.value = when (val result = RecipeExporter.importSharedRecipe(repository, prompt.recipe, prompt.photos, targetBookId, newBookName)) {
                    is SharedRecipeImportResult.Success -> {
                        val book = repository.books.recipeBookName(result.bookId).orEmpty()
                        L10n.str(
                            when {
                                result.unchanged -> R.string.shared_recipe_unchanged_x_x
                                result.updated -> R.string.shared_recipe_updated_x_x
                                else -> R.string.shared_recipe_saved_x_x
                            },
                            prompt.recipe.name, book
                        )
                    }
                    is SharedRecipeImportResult.Error -> result.reason
                }
            } finally {
                _importingBook.value = false
            }
        }
    }

    /** Not imported: the photos already copied for it are deleted. */
    fun dismissIncomingRecipe() {
        _incomingRecipe.value?.photos?.forEach { PhotoStorage.deleteFile(it.uri) }
        _incomingRecipe.value = null
    }

    // --- Selection of books (long press), the same as for recipes ---

    private val _selectedBookIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedBookIds: StateFlow<Set<Long>> = _selectedBookIds

    fun startSelection(id: Long) {
        _selectedBookIds.value = setOf(id)
    }

    fun toggleSelection(id: Long) {
        _selectedBookIds.update { current -> if (id in current) current - id else current + id }
    }

    fun selectBooks(ids: Collection<Long>) {
        _selectedBookIds.value = ids.toSet()
    }

    fun clearSelection() {
        _selectedBookIds.value = emptySet()
    }

    private fun selectedBooks(): List<RecipeBookSummary> {
        val ids = _selectedBookIds.value
        return books.value.orEmpty().filter { it.id in ids }
    }

    /** Pins the selected books, or unpins them when they all are pinned already. */
    fun togglePinnedSelected() {
        val selected = selectedBooks()
        val pin = !selected.all { it.isPinned }
        clearSelection()
        viewModelScope.launch { selected.forEach { repository.books.setRecipeBookPinned(it.id, pin) } }
    }

    /**
     * Deletes the selected books: packs are uninstalled with their recipes and synced books are
     * removed from this device with theirs (they stay on the server); one's own books only when
     * empty, as from the book editor (their recipes are moved or deleted first).
     */
    fun deleteSelected() {
        val selected = selectedBooks()
        clearSelection()
        val packs = selected.filter { it.isPack }.map { it.id }.toSet()
        val synced = selected.filter { !it.isPack && it.isSynced }.map { it.id }.toSet()
        val empty = selected.filter { !it.isPack && !it.isSynced && it.recipeCount == 0 }.map { it.id }.toSet()
        val kept = selected.size - packs.size - synced.size - empty.size
        val deleted = packs.size + synced.size + empty.size
        if (deleted > 0) {
            // "Undo" is offered for a while (see PendingDeletions); books with recipes are kept.
            repository.books.deleteRecipeBooksWithUndo(
                empty,
                packs,
                syncedIds = synced,
                message = listOfNotNull(
                    if (deleted == 1) L10n.str(R.string.book_deleted) else L10n.str(R.string.books_deleted_n, deleted),
                    L10n.plural(R.plurals.books_not_deleted_n, kept).takeIf { kept > 0 }
                ).joinToString(". ")
            )
        } else if (kept > 0) {
            _syncMessage.value = L10n.plural(R.plurals.books_not_deleted_n, kept)
        }
    }

    /** A "Share" option for the selected books (see FileExports.shareBooksAs); packs are not sent. */
    fun shareSelectedAs(context: Context, action: ShareAction) {
        val ids = selectedBooks().filter { it.canBeShared }.map { it.id }
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val books = ids.mapNotNull { repository.books.getRecipeBookOnce(it) }
            val started = FileExports.shareBooksAs(context, books, action) { ids.flatMap { repository.getRecipesForBookOnce(it) } }
            if (started) clearSelection() else _syncMessage.value = L10n.str(R.string.pdf_already_running)
        }
    }

    fun setViewMode(mode: RecipeListViewMode) {
        viewModelScope.launch { settingsRepository.setRecipeBookListViewMode(mode) }
    }

    /**
     * Report of the last uncaught crash (see CrashReporter), if any. Local only; nothing is sent.
     */
    private val _crashReport = MutableStateFlow(CrashReporter.pendingReport())
    val crashReport: StateFlow<String?> = _crashReport

    /** A newer version, found when the app opens (see [checkForUpdate]). */
    private val _availableUpdate = MutableStateFlow<AvailableUpdate?>(null)
    val availableUpdate: StateFlow<AvailableUpdate?> = _availableUpdate
    private var updateCheckStarted = false

    /**
     * Looks for a newer Miga each time the app opens, the way this build updates (UpdateSource:
     * Google Play or GitHub Releases), unless the user said "Not now" to that version. Once per
     * ViewModel instance, so coming back to the books tab does not ask again.
     */
    fun checkForUpdate(context: Context) {
        if (updateCheckStarted) return
        updateCheckStarted = true
        val appContext = context.applicationContext
        viewModelScope.launch {
            val update = UpdateSource.check(appContext) ?: return@launch
            if (update.key != settingsRepository.dismissedUpdateVersion()) _availableUpdate.value = update
        }
    }

    /** [forever] ("Not now") stops announcing this version; otherwise it comes back the next time the app opens. */
    fun dismissUpdate(forever: Boolean) {
        val update = _availableUpdate.value ?: return
        _availableUpdate.value = null
        if (forever) viewModelScope.launch { settingsRepository.setDismissedUpdateVersion(update.key) }
    }

    fun dismissCrashReport() {
        CrashReporter.dismiss()
        _crashReport.value = null
    }

    /** Index in TesterThanks.MESSAGES of the thank-you to show to a beta tester, if due. */
    private val _testerThanks = MutableStateFlow<Int?>(null)
    val testerThanks: StateFlow<Int?> = _testerThanks
    private var testerThanksChecked = false

    /** Done once the versions seen are recorded (whether this install is a beta tester included). */
    private val versionsRecorded = CompletableDeferred<Unit>()

    /**
     * Thanks a closed beta tester once Miga is public (see TesterThanks). Only the Play build
     * installed from Play: there the testing programme exists.
     */
    fun checkTesterThanks(context: Context) {
        if (testerThanksChecked) return
        testerThanksChecked = true
        if (BuildConfig.FLAVOR != "play" || !AppInstallSource.isGooglePlay(context)) return
        viewModelScope.launch {
            versionsRecorded.await()
            val tester = settingsRepository.isBetaTester() ?: return@launch
            val nextDay = settingsRepository.testerThanksNextDay()
            val today = LocalDate.now().toEpochDay()
            if (!tester || nextDay == TesterThanks.NEVER || (nextDay != null && today < nextDay)) return@launch
            val latest = AppUpdateClient.fetchLatest()?.versionName
            if (TesterThanks.isDue(tester, latest, nextDay, today)) _testerThanks.value = TesterThanks.pick()
        }
    }

    /** The tester chose the public version ([leave]), stays in the beta, or closed the message. */
    fun answerTesterThanks(leave: Boolean, chose: Boolean) {
        _testerThanks.value = null
        val today = LocalDate.now().toEpochDay()
        val next = when {
            leave -> TesterThanks.NEVER
            chose -> today + TesterThanks.REMIND_AFTER_DAYS
            else -> today + TesterThanks.REMIND_AFTER_DISMISS_DAYS
        }
        viewModelScope.launch { settingsRepository.setTesterThanksNextDay(next) }
    }

    init {
        viewModelScope.launch {
            // Normally already done by the app (see MigaNavHost); waits for it otherwise.
            WhatsNew.load(settingsRepository, BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME)
            versionsRecorded.complete(Unit)
        }
    }

    /**
     * Syncs every configured connection when the app opens, so changes from other devices on the
     * same namespace arrive without a manual sync. Runs once per ViewModel instance (which lives as
     * long as the books tab) to avoid syncing on every recomposition or tab switch.
     */
    fun syncAllOnOpen(context: Context) {
        if (autoSyncStarted) return
        autoSyncStarted = true
        viewModelScope.launch {
            repository.sync.observeSyncConnections().first().forEach { connection ->
                syncEngine.syncConnection(context, connection.id)
            }
        }
    }
}

/** A server book this phone does not have, listed under "Available on the server". */
data class AvailableServerBook(val connectionId: Long, val connectionLabel: String, val dto: ServerBookDto)
