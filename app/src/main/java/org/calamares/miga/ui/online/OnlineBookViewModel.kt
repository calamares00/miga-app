package org.calamares.miga.ui.online

import android.content.Context
import androidx.lifecycle.ViewModel
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.data.sync.ServerBookActionResult
import org.calamares.miga.data.sync.ServerBookActions
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.calamares.miga.data.allergens.Allergen
import org.calamares.miga.data.health.HealthPrefs
import org.calamares.miga.data.local.SettingsRepository
import org.calamares.miga.data.model.RecipeBook
import org.calamares.miga.data.model.SyncConnection
import org.calamares.miga.data.repository.OnlineRecipeMark
import org.calamares.miga.data.repository.RecipeRepository
import org.calamares.miga.data.sync.OnlineFacetsDto
import org.calamares.miga.data.sync.OnlinePhotoSize
import org.calamares.miga.data.sync.OnlineQuery
import org.calamares.miga.data.sync.OnlineRecipeSummaryDto
import org.calamares.miga.data.sync.OnlineResult
import org.calamares.miga.data.sync.OnlineSort
import org.calamares.miga.data.sync.SyncClient
import org.calamares.miga.data.sync.ONLINE_PAGE_SIZE
import org.calamares.miga.data.sync.nextOffset
import org.calamares.miga.data.sync.onlinePhotoPath
import org.calamares.miga.data.sync.sorted

/**
 * What the online book screen shows. [rows] come from the server page by page; without a
 * connection ([offline]) they are the recipes kept on this phone and the favourites.
 */
data class OnlineBookUiState(
    val book: RecipeBook? = null,
    val query: OnlineQuery = OnlineQuery(),
    val onlyFavorites: Boolean = false,
    val rows: List<OnlineRecipeSummaryDto> = emptyList(),
    val total: Int? = null,
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val nextOffset: Int? = null,
    val error: String? = null,
    val offline: Boolean = false,
    val facets: OnlineFacetsDto? = null,
    /** Every category with matches when the list is grouped; empty in a plain list. */
    val categories: List<OnlineCategory> = emptyList(),
    /** Categories with no more rows to ask for, whatever their count said. */
    val finished: Set<String?> = emptySet()
) {
    val grouped: Boolean get() = categories.isNotEmpty()

    /** As in a downloaded book, searching or filtering shows every category open. */
    val canCollapse: Boolean get() = grouped && !onlyFavorites && query.text.isBlank() && !query.hasFilters

    private fun isCollapsed(category: OnlineCategory, collapsed: Set<String>) = canCollapse && category.key in collapsed

    private fun isComplete(category: OnlineCategory) =
        category.name in finished || rows.count { it.categoryName == category.name } >= category.count

    /** The first open category with rows left to load. */
    fun nextToLoad(collapsed: Set<String>): OnlineCategory? = categories.firstOrNull { !isCollapsed(it, collapsed) && !isComplete(it) }

    /** The categories to show: up to the one still loading, so that nothing is inserted above what is on screen. */
    fun sections(collapsed: Set<String>): List<OnlineSection> {
        val loading = nextToLoad(collapsed)
        val shown = if (loading == null) categories else categories.take(categories.indexOf(loading) + 1)
        val byCategory = rows.groupBy { it.categoryName }
        return shown.map { category ->
            val closed = isCollapsed(category, collapsed)
            OnlineSection(category, closed, if (closed) emptyList() else byCategory[category.name].orEmpty())
        }
    }

    /** The server knows the recipes' dates (miga-server 1.14.0): the list can be sorted by them. */
    val canSort: Boolean get() = query.sort != OnlineSort.NAME || rows.any { it.createdAt != null }
}

/**
 * An online book (see OnlineBooksRepository): its recipes searched, filtered and listed on the
 * server, [ONLINE_PAGE_SIZE][org.calamares.miga.data.sync.ONLINE_PAGE_SIZE] at a time, with the
 * user's favourites kept on this phone.
 */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class OnlineBookViewModel(
    private val repository: RecipeRepository,
    val bookId: Long,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _state = MutableStateFlow(OnlineBookUiState())
    val state: StateFlow<OnlineBookUiState> = _state.asStateFlow()

    /** The connection, for the thumbnails' address and headers. */
    private val _connection = MutableStateFlow<SyncConnection?>(null)
    val connection: StateFlow<SyncConnection?> = _connection.asStateFlow()

    /** What the search field shows, ahead of the debounced query. */
    private val _text = MutableStateFlow("")
    val text: StateFlow<String> = _text.asStateFlow()

    val healthPrefs: StateFlow<HealthPrefs> = settingsRepository.observeHealthPrefs()
        .stateIn(viewModelScope, SharingStarted.Eagerly, HealthPrefs())

    /** The user's favourites and ratings in this book, by recipe uid. */
    val marks: StateFlow<Map<String, OnlineRecipeMark>> = _state.map { it.book?.uid }.distinctUntilChanged()
        .flatMapLatest { uid -> if (uid == null) flowOf(emptyMap()) else repository.online.observeMarks(uid) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /** Recipes of this book kept on this phone (they open without a connection). */
    val cachedUids: StateFlow<Set<String>> = _state.map { it.book?.uid }.distinctUntilChanged()
        .flatMapLatest { uid -> if (uid == null) flowOf(emptySet()) else repository.online.observeCachedUids(uid) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    /** Categories the user has collapsed in this book, remembered as in a downloaded one. */
    private val _collapsed = MutableStateFlow<Set<String>>(emptySet())
    val collapsed: StateFlow<Set<String>> = _collapsed.asStateFlow()

    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            val book = repository.books.getRecipeBookOnce(bookId)
            _connection.value = book?.syncConnectionId?.let { repository.sync.getSyncConnectionOnce(it) }
            // Searches start without the user's allergens when they asked for it (Settings > Health).
            val prefs = settingsRepository.observeHealthPrefs().first()
            val without = if (prefs.hideMineInSearch) prefs.myAllergens.map { it.name }.toSet() else emptySet()
            val byCategory = settingsRepository.observeRecipesByCategory().first()
            _collapsed.value = settingsRepository.observeCollapsedCategories(bookId).first()
            _state.update { it.copy(book = book, query = it.query.copy(without = without, byCategory = byCategory)) }
            reload()
            settingsRepository.observeRecipesByCategory().distinctUntilChanged().collect { grouped ->
                if (grouped != _state.value.query.byCategory) setQuery(_state.value.query.copy(byCategory = grouped))
            }
        }
        viewModelScope.launch {
            _text.drop(1).debounce(SEARCH_DEBOUNCE_MILLIS).distinctUntilChanged().collect { text ->
                _state.update { it.copy(query = it.query.copy(text = text)) }
                reload()
            }
        }
        // A favourites list follows the marks as they change.
        viewModelScope.launch {
            combine(marks, _state.map { it.onlyFavorites }.distinctUntilChanged()) { _, only -> only }.collect { only ->
                if (only) showFavorites()
            }
        }
    }

    private val bookActions = ServerBookActions(repository)

    /** "Download to the phone" or "Remove from my books" is running. */
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    /** Downloads this book: it leaves the online list; [onDone] gets the message and whether it worked. */
    fun download(context: Context, onDone: (message: String, done: Boolean) -> Unit) {
        val book = _state.value.book ?: return
        val connectionId = book.syncConnectionId ?: return
        if (_busy.value) return
        val appContext = context.applicationContext
        _busy.value = true
        viewModelScope.launch {
            val result = try {
                bookActions.download(appContext, connectionId, book.uid)
            } finally {
                _busy.value = false
            }
            when (result) {
                ServerBookActionResult.Done -> onDone(L10n.str(R.string.server_book_downloaded_x, book.name), true)
                is ServerBookActionResult.Failed -> onDone(L10n.str(R.string.server_books_not_saved, result.reason), false)
            }
        }
    }

    /** Takes this online book off the library; it stays on the server. */
    fun removeFromLibrary(onDone: (String) -> Unit) {
        val book = _state.value.book ?: return
        viewModelScope.launch {
            bookActions.removeOnline(book.id)
            onDone(L10n.str(R.string.removed_from_my_books_x, book.name))
        }
    }

    fun setText(text: String) {
        _text.value = text
    }

    fun setQuery(query: OnlineQuery) {
        _state.update { it.copy(query = query.copy(text = it.query.text)) }
        reload()
    }

    fun clearFilters() = setQuery(OnlineQuery(sort = _state.value.query.sort, byCategory = _state.value.query.byCategory))

    fun setOnlyFavorites(only: Boolean) {
        _state.update { it.copy(onlyFavorites = only) }
        if (!only) reload()
    }

    /** Starts the list again from the first page (new search or filter, or "Retry"). */
    fun reload() {
        loadJob?.cancel()
        _state.update { it.copy(loadingMore = false) }
        if (_state.value.onlyFavorites) {
            showFavorites()
            return
        }
        loadJob = viewModelScope.launch {
            val connection = _connection.value
            val bookUid = _state.value.book?.uid
            if (connection == null || bookUid == null) {
                _state.update { it.copy(loading = false, error = it.error) }
                return@launch
            }
            _state.update { it.copy(loading = true, error = null) }
            val query = _state.value.query
            if (query.byCategory) loadGrouped(connection, bookUid, query) else loadPlain(connection, bookUid, query)
        }
    }

    private suspend fun loadPlain(connection: SyncConnection, bookUid: String, query: OnlineQuery) {
        when (val page = SyncClient.fetchOnlineRecipes(connection, bookUid, query, 0)) {
            is OnlineResult.Success -> _state.update {
                it.copy(
                    rows = page.value.recipes, categories = emptyList(), total = page.value.total, nextOffset = page.value.nextOffset(),
                    loading = false, offline = false, error = null
                )
            }
            OnlineResult.NotFound -> showNotFound()
            is OnlineResult.Error -> showKept(page.reason, page.offline)
        }
        // The chips' counts follow the filters; they can come a moment later.
        (SyncClient.fetchOnlineFacets(connection, bookUid, query) as? OnlineResult.Success)?.let { facets ->
            _state.update { it.copy(facets = facets.value) }
        }
    }

    /** The categories with their counts first, and then the recipes of the open ones, in order. */
    private suspend fun loadGrouped(connection: SyncConnection, bookUid: String, query: OnlineQuery) {
        when (val facets = SyncClient.fetchOnlineFacets(connection, bookUid, query)) {
            is OnlineResult.Success -> {
                val start = _state.value.copy(
                    rows = emptyList(), categories = onlineCategories(facets.value.categories.associate { it.value to it.count }),
                    finished = emptySet(), facets = facets.value, total = facets.value.total, nextOffset = null, offline = false, error = null
                )
                val (filled, failure) = fill(connection, bookUid, start)
                if (failure != null && filled.rows.isEmpty()) showKept(failure.reason, failure.offline)
                else _state.update {
                    it.copy(
                        rows = filled.rows, categories = filled.categories, finished = filled.finished, facets = filled.facets,
                        total = filled.total, nextOffset = null, loading = false, offline = false, error = failure?.reason
                    )
                }
            }
            OnlineResult.NotFound -> showNotFound()
            is OnlineResult.Error -> showKept(facets.reason, facets.offline)
        }
    }

    /** [start] with about a page more of rows, from as many open categories as it takes. */
    private suspend fun fill(connection: SyncConnection, bookUid: String, start: OnlineBookUiState): Pair<OnlineBookUiState, OnlineResult.Error?> {
        var filled = start
        while (filled.rows.size - start.rows.size < ONLINE_PAGE_SIZE) {
            val category = filled.nextToLoad(_collapsed.value) ?: break
            val query = filled.query.copy(categories = setOf(category.name.orEmpty()))
            val offset = filled.rows.count { it.categoryName == category.name }
            when (val page = SyncClient.fetchOnlineRecipes(connection, bookUid, query, offset)) {
                is OnlineResult.Success -> {
                    // Rows already listed are not repeated if the content moved meanwhile.
                    val known = filled.rows.map { it.uid }.toSet()
                    val fresh = page.value.recipes.filter { it.uid !in known }
                    val last = page.value.nextOffset() == null || fresh.isEmpty()
                    filled = filled.copy(rows = filled.rows + fresh, finished = if (last) filled.finished + category.name else filled.finished)
                }
                OnlineResult.NotFound -> return filled to OnlineResult.Error(NOT_FOUND, offline = false)
                is OnlineResult.Error -> return filled to page
            }
        }
        return filled to null
    }

    private fun showNotFound() = _state.update {
        it.copy(loading = false, rows = emptyList(), categories = emptyList(), total = 0, nextOffset = null, error = NOT_FOUND)
    }

    /** The next page, when the list reaches its end. */
    fun loadMore() {
        val current = _state.value
        if (current.loading || current.loadingMore || current.onlyFavorites || current.offline) return
        val connection = _connection.value ?: return
        val bookUid = current.book?.uid ?: return
        if (current.grouped) {
            if (current.nextToLoad(_collapsed.value) == null) return
            _state.update { it.copy(loadingMore = true) }
            loadJob = viewModelScope.launch {
                val (filled, failure) = fill(connection, bookUid, current)
                _state.update { it.copy(rows = filled.rows, finished = filled.finished, loadingMore = false, error = failure?.reason) }
            }
            return
        }
        val offset = current.nextOffset ?: return
        _state.update { it.copy(loadingMore = true) }
        loadJob = viewModelScope.launch {
            when (val page = SyncClient.fetchOnlineRecipes(connection, bookUid, current.query, offset)) {
                is OnlineResult.Success -> _state.update {
                    // Rows already listed are not repeated if the content moved meanwhile.
                    val known = it.rows.map { row -> row.uid }.toSet()
                    it.copy(rows = it.rows + page.value.recipes.filter { row -> row.uid !in known }, total = page.value.total,
                        nextOffset = page.value.nextOffset(), loadingMore = false)
                }
                else -> _state.update { it.copy(loadingMore = false, error = (page as? OnlineResult.Error)?.reason) }
            }
        }
    }

    /** Without a connection: what this phone keeps of the book, favourites included. */
    private suspend fun showKept(reason: String, offline: Boolean) {
        val bookUid = _state.value.book?.uid ?: return
        val kept = repository.online.cachedSummaries(bookUid)
        val favourites = marks.value.values.mapNotNull { mark -> mark.summary?.takeIf { mark.isFavorite } }
        val rows = (kept + favourites).distinctBy { it.uid }.filter { matchesText(it, _state.value.query.text) }
        _state.update { it.copy(rows = it.query.sort.sorted(rows), categories = it.query.categoriesOf(rows), finished = emptySet(), total = null, nextOffset = null, loading = false, offline = offline, error = reason) }
    }

    private fun showFavorites() {
        val text = _state.value.query.text
        val rows = marks.value.values.filter { it.isFavorite }.mapNotNull { it.summary }
            .filter { matchesText(it, text) }.let(_state.value.query.sort::sorted)
        _state.update { it.copy(rows = rows, categories = it.query.categoriesOf(rows), finished = emptySet(), total = rows.size, nextOffset = null, loading = false, error = null) }
    }

    /** The categories of a list made on the phone (favourites, or without a connection). */
    private fun OnlineQuery.categoriesOf(rows: List<OnlineRecipeSummaryDto>): List<OnlineCategory> =
        if (byCategory) onlineCategories(rows.groupingBy { it.categoryName }.eachCount()) else emptyList()

    fun toggleCategory(category: OnlineCategory) =
        setCollapsed(if (category.key in _collapsed.value) _collapsed.value - category.key else _collapsed.value + category.key)

    fun collapseAllCategories() = setCollapsed(_state.value.categories.map { it.key }.toSet())

    fun expandAllCategories() = setCollapsed(emptySet())

    private fun setCollapsed(categories: Set<String>) {
        _collapsed.value = categories
        viewModelScope.launch { settingsRepository.setCollapsedCategories(bookId, categories) }
        // One just opened may have nothing loaded yet.
        loadMore()
    }

    fun setByCategory(grouped: Boolean) {
        viewModelScope.launch { settingsRepository.setRecipesByCategory(grouped) }
    }

    private fun matchesText(row: OnlineRecipeSummaryDto, text: String): Boolean {
        val words = text.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val haystack = (listOf(row.name, row.categoryName.orEmpty()) + row.tags).joinToString(" ").lowercase()
        return words.all { it in haystack }
    }

    fun toggleFavorite(row: OnlineRecipeSummaryDto) {
        val favourite = marks.value[row.uid]?.isFavorite == true
        viewModelScope.launch { repository.online.setFavorite(row, !favourite) }
    }

    /** The full address of a recipe's thumbnail, or null without a photo. */
    fun thumbnailUrl(row: OnlineRecipeSummaryDto): String? {
        val connection = _connection.value ?: return null
        val photo = row.coverPhotoUid ?: return null
        return connection.serverUrl + onlinePhotoPath(row.uid, photo, OnlinePhotoSize.THUMBNAIL, row.coverPhotoVersion)
    }

    /** The user's allergens to warn about on the cards (Settings > Health). */
    fun warnAbout(prefs: HealthPrefs): Set<Allergen> = if (prefs.warnInLists) prefs.myAllergens else emptySet()

    companion object {
        const val SEARCH_DEBOUNCE_MILLIS = 400L
        /** Marker for [OnlineBookUiState.error]: the book is no longer on the server. */
        const val NOT_FOUND = "not-found"
    }
}
