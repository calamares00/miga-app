package org.calamares.miga.ui.search

import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapLatest
import org.calamares.miga.data.sync.OnlinePhotoSize
import org.calamares.miga.data.sync.OnlineQuery
import org.calamares.miga.data.sync.OnlineResult
import org.calamares.miga.data.sync.SyncClient
import org.calamares.miga.data.sync.onlinePhotoPath
import org.calamares.miga.data.sync.toOnlineQuery
import org.calamares.miga.data.sync.toSummary
import org.calamares.miga.data.sync.matches
import org.calamares.miga.data.model.SyncConnection
import org.calamares.miga.data.repository.OnlineMarkedRecipe

import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import org.calamares.miga.data.health.withHealthDefaults
import org.calamares.miga.data.health.allergenWarnings
import org.calamares.miga.data.allergens.Allergen
import org.calamares.miga.data.model.recipesWithWhatYouHave
import org.calamares.miga.data.model.PantryMatch
import org.calamares.miga.data.model.SavedFilter
import org.calamares.miga.data.local.SettingsRepository
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import org.calamares.miga.data.local.entity.CategoryEntity
import org.calamares.miga.data.local.entity.TagEntity
import org.calamares.miga.data.local.entity.UtensilEntity
import org.calamares.miga.data.model.Recipe
import org.calamares.miga.data.model.RecipeFilter
import org.calamares.miga.data.model.applyFilter
import org.calamares.miga.data.repository.RecipeRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchResult(
    val recipeId: Long,
    val recipeName: String,
    val bookName: String,
    val photoUri: String?,
    val difficultyLabel: String,
    /** The user's allergens this recipe has, for a warning (Settings > Health). */
    val warnAllergens: List<Allergen> = emptyList()
)

/**
 * [this] marked online recipe as a search hit; [connections] give its thumbnail's address and
 * headers (none when its server is gone).
 */
fun OnlineMarkedRecipe.toHit(connections: Map<Long, SyncConnection>, warnAbout: Set<Allergen>): OnlineSearchHit {
    val connection = connections[connectionId]
    val url = connection?.let { c -> summary.coverPhotoUid?.let { c.serverUrl + onlinePhotoPath(summary.uid, it, OnlinePhotoSize.THUMBNAIL, summary.coverPhotoVersion) } }
    val row = summary.toSummary(url, isFavorite = isFavorite, warnAbout = warnAbout)
    return OnlineSearchHit(
        bookId, summary.uid,
        SearchResult(row.id, summary.name, bookName, url, row.difficulty.label, row.warnAllergens),
        url, connection?.let { SyncClient.photoHeaders(it) }.orEmpty()
    )
}

/** A recipe of an online book found by the search (see [GlobalSearchViewModel.onlineHits]). */
data class OnlineSearchHit(
    val bookId: Long,
    val uid: String,
    val result: SearchResult,
    /** Address and headers of its thumbnail. */
    val photoUrl: String?,
    val photoHeaders: Map<String, String>
)

data class GlobalSearchUiState(
    val isLoading: Boolean = true,
    val results: List<SearchResult> = emptyList(),
    val availableCategories: List<String> = emptyList(),
    val availableTags: List<String> = emptyList(),
    val availableUtensils: List<String> = emptyList(),
    val availableIngredients: List<String> = emptyList(),
    /** Country codes of the origins the recipes have, for the origin filter. */
    val availableOrigins: List<String> = emptyList()
)

private data class FilterOptions(
    val categories: List<CategoryEntity>,
    val tags: List<TagEntity>,
    val utensils: List<UtensilEntity>,
    val ingredientNames: List<String>
)

class GlobalSearchViewModel(
    private val repository: RecipeRepository,
    private val settingsRepository: SettingsRepository,
    /** True on the Favourites tab: "only favourites" is fixed and clearing filters keeps it. */
    private val initialOnlyFavorites: Boolean = false,
    /** Filter to start with, when opened from the statistics (see SearchRequests). */
    initialFilter: RecipeFilter? = null
) : ViewModel() {

    private val _filter = MutableStateFlow(initialFilter ?: RecipeFilter(onlyFavorites = initialOnlyFavorites))
    val filter: StateFlow<RecipeFilter> = _filter

    private val filterOptions = combine(
        repository.observeCategories(),
        repository.observeTags(),
        repository.observeUtensils(),
        repository.observeIngredientNames()
    ) { categories, tags, utensils, ingredientNames -> FilterOptions(categories, tags, utensils, ingredientNames) }

    init {
        // Searches start with the user's health conditions (Settings > Health), except when
        // opened from the statistics with a filter of their own.
        if (initialFilter == null) {
            viewModelScope.launch {
                val health = settingsRepository.observeHealthPrefs().first()
                _filter.update { it.withHealthDefaults(health) }
            }
        }
    }

    val uiState: StateFlow<GlobalSearchUiState> = combine(
        repository.observeAllRecipes(),
        _filter,
        filterOptions,
        settingsRepository.observeHealthPrefs().map { it.listWarnings }
    ) { recipes, filter, options, warnings ->
        GlobalSearchUiState(
            isLoading = false,
            results = recipes.applyFilter(filter).map { it.toSearchResult().copy(warnAllergens = it.allergenWarnings(warnings)) },
            availableCategories = options.categories.map { it.name },
            availableTags = options.tags.map { it.name },
            availableUtensils = options.utensils.map { it.name },
            availableIngredients = options.ingredientNames,
            availableOrigins = recipes.mapNotNull { it.originCountry }.distinct()
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), GlobalSearchUiState())

    /** Latest searches and searches saved by name, offered while the search is empty. */
    val recentSearches: StateFlow<List<String>> = settingsRepository.observeRecentSearches()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val savedFilters: StateFlow<List<SavedFilter>> = settingsRepository.observeSavedFilters()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Remembers the current text as a recent search (on the keyboard's search key or opening a result). */
    fun rememberQuery() {
        val query = _filter.value.query
        if (query.isNotBlank()) viewModelScope.launch { settingsRepository.addRecentSearch(query) }
    }

    fun clearRecentSearches() {
        viewModelScope.launch { settingsRepository.clearRecentSearches() }
    }

    fun saveCurrentFilter(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { settingsRepository.saveFilter(SavedFilter.from(name, _filter.value)) }
    }

    fun applySavedFilter(saved: SavedFilter) {
        _filter.value = saved.toFilter().let { if (initialOnlyFavorites) it.copy(onlyFavorites = true) else it }
    }

    fun deleteSavedFilter(saved: SavedFilter) {
        viewModelScope.launch { settingsRepository.deleteSavedFilter(saved.name) }
    }

    // --- Online books (miga-server 1.10.0) ---

    /**
     * The search also looks in the online books, on their servers, when there is text to search
     * (the search tab only). Without a connection there are simply no online results.
     */
    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    val onlineHits: StateFlow<List<OnlineSearchHit>> = if (initialOnlyFavorites || initialFilter?.onlyFavorites == true || initialFilter?.onlyRated == true) {
        // Favourites and ratings of online recipes are kept on the phone: listed without a connection.
        combine(
            _filter,
            repository.online.observeMarkedRecipes(),
            repository.sync.observeSyncConnections(),
            settingsRepository.observeHealthPrefs()
        ) { filter, marked, connections, health ->
            val byId = connections.associateBy { it.id }
            marked.filter { it.matches(filter) }.map { it.toHit(byId, health.listWarnings) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    } else if (initialFilter != null) {
        MutableStateFlow(emptyList())
    } else {
        _filter.debounce(ONLINE_SEARCH_DEBOUNCE_MILLIS).map { it.toOnlineQuery() }.distinctUntilChanged()
            .mapLatest { query -> if (query == null) emptyList() else searchOnline(query) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    }

    private suspend fun searchOnline(query: OnlineQuery): List<OnlineSearchHit> {
        val warnings = settingsRepository.observeHealthPrefs().first().listWarnings
        return repository.sync.observeSyncConnections().first().flatMap { connection ->
            val books = repository.online.onlineBooks(connection.id)
            if (books.isEmpty()) return@flatMap emptyList()
            val page = SyncClient.fetchOnlineRecipes(connection, null, query.copy(books = books.keys), 0, ONLINE_SEARCH_LIMIT)
            val rows = (page as? OnlineResult.Success)?.value?.recipes.orEmpty()
            val headers = SyncClient.photoHeaders(connection)
            rows.mapNotNull { row ->
                val book = books[row.bookUid] ?: return@mapNotNull null
                val url = row.coverPhotoUid?.let { connection.serverUrl + onlinePhotoPath(row.uid, it, OnlinePhotoSize.THUMBNAIL, row.coverPhotoVersion) }
                val summary = row.toSummary(url, isFavorite = false, warnAbout = warnings)
                OnlineSearchHit(
                    book.id, row.uid,
                    SearchResult(summary.id, row.name, book.name, url, summary.difficulty.label, summary.warnAllergens),
                    url, headers
                )
            }
        }
    }

    // --- What can I cook with what I have ---

    private val _pantryMode = MutableStateFlow(false)
    /** True while the screen shows recipes for what the user has instead of the search results. */
    val pantryMode: StateFlow<Boolean> = _pantryMode

    val pantryItems: StateFlow<List<String>> = settingsRepository.observePantryItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pantryMatches: StateFlow<List<PantryMatch>> = combine(repository.observeAllRecipes(), settingsRepository.observePantryItems()) { recipes, have ->
        recipesWithWhatYouHave(recipes, have)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setPantryMode(on: Boolean) {
        _pantryMode.value = on
    }

    /** Adds what was typed; commas separate several ("eggs, potatoes"). */
    fun addPantryItems(text: String) {
        val added = text.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }
        if (added.isEmpty()) return
        viewModelScope.launch { settingsRepository.setPantryItems(pantryItems.value + added) }
    }

    fun removePantryItem(item: String) {
        viewModelScope.launch { settingsRepository.setPantryItems(pantryItems.value - item) }
    }

    fun clearPantry() {
        viewModelScope.launch { settingsRepository.setPantryItems(emptyList()) }
    }

    fun updateQuery(query: String) {
        _filter.update { it.copy(query = query) }
    }

    fun applyFilter(newFilter: RecipeFilter) {
        _filter.value = newFilter
    }

    fun clearFilters() {
        _filter.update {
            it.copy(
                categoryNames = emptySet(),
                difficulties = emptySet(),
                utensils = emptySet(),
                tags = emptySet(),
                ingredients = emptySet(),
                origins = emptySet(),
                withoutAllergens = emptySet(),
                allowMayContain = false,
                coeliacFriendly = false,
                onlyFavorites = initialOnlyFavorites
            ).withoutStatsConditions()
        }
    }

    private val _selectedIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedIds: StateFlow<Set<Long>> = _selectedIds

    fun toggleSelection(id: Long) {
        _selectedIds.update { current -> if (id in current) current - id else current + id }
    }

    fun startSelection(id: Long) {
        _selectedIds.value = setOf(id)
    }

    fun clearSelection() {
        _selectedIds.value = emptySet()
    }

    /**
     * Adds the ingredients of every selected recipe to the shopping list and leaves selection mode.
     */
    fun addSelectedToShoppingList() {
        viewModelScope.launch {
            val ids = _selectedIds.value
            val recipes = repository.getAllRecipesOnce().filter { it.id in ids }
            val allIngredients = recipes.flatMap { recipe -> recipe.ingredientGroups.flatMap { it.ingredients } }
            repository.shopping.addIngredientsToShoppingList(allIngredients)
            _selectedIds.value = emptySet()
        }
    }
}

private const val ONLINE_SEARCH_DEBOUNCE_MILLIS = 500L
/** Online results shown per server: the first ones by name; the book itself lists them all. */
private const val ONLINE_SEARCH_LIMIT = 30

private fun Recipe.toSearchResult() = SearchResult(
    recipeId = id,
    recipeName = name,
    bookName = recipeBookName,
    photoUri = photos.firstOrNull { it.isCover }?.uri ?: photos.firstOrNull()?.uri,
    difficultyLabel = difficulty.label
)
