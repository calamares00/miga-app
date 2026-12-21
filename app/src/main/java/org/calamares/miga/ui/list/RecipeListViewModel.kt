package org.calamares.miga.ui.list

import org.calamares.miga.data.ai.recipeIngredientsText
import org.calamares.miga.data.ai.recipeStepsText
import org.calamares.miga.data.health.withHealthDefaults
import org.calamares.miga.data.health.allergenWarnings
import org.calamares.miga.data.allergens.Allergen
import org.calamares.miga.L10n
import org.calamares.miga.R
import android.content.Context
import android.widget.Toast
import org.calamares.miga.data.export.ExportFormat
import org.calamares.miga.data.export.FileExports
import org.calamares.miga.data.export.ShareAction
import org.calamares.miga.data.export.LibraryImportResult
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import org.calamares.miga.data.export.RecipeExporter
import org.calamares.miga.data.export.RecipeImportResult
import org.calamares.miga.data.export.toDraft
import org.calamares.miga.data.local.SettingsRepository
import org.calamares.miga.data.local.entity.CategoryEntity
import org.calamares.miga.data.local.entity.TagEntity
import org.calamares.miga.data.local.entity.UtensilEntity
import org.calamares.miga.data.model.Recipe
import org.calamares.miga.data.model.Difficulty
import org.calamares.miga.data.model.RecipeBookSummary
import org.calamares.miga.data.model.RecipeDraft
import org.calamares.miga.data.model.RecipePhoto
import org.calamares.miga.data.model.toDraft
import org.calamares.miga.data.repository.copyRecipeToBook
import org.calamares.miga.data.local.PhotoStorage
import org.calamares.miga.data.ai.AiKeepAlive
import org.calamares.miga.data.ai.aiCandidates
import org.calamares.miga.data.ai.runAi
import org.calamares.miga.data.health.RecipeHealthResult
import org.calamares.miga.data.health.analyzeHealthiness
import org.calamares.miga.data.nutrition.RecipeNutritionResult
import org.calamares.miga.data.nutrition.analyzeNutrition
import org.calamares.miga.data.model.RecipeFilter
import org.calamares.miga.data.model.RecipeListViewMode
import org.calamares.miga.data.model.RecipeSummary
import org.calamares.miga.data.model.UNCATEGORIZED_CATEGORY_LABEL
import org.calamares.miga.data.model.applyFilter
import org.calamares.miga.data.model.toSummary
import org.calamares.miga.data.repository.RecipeRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RecipeGroup(
    val categoryName: String,
    val recipes: List<RecipeSummary>
)

data class RecipeListUiState(
    val isLoading: Boolean = true,
    val bookName: String = "",
    /** The book's description and author, shown above its recipes (see RecipeBookEntity.description). */
    val bookDescription: String = "",
    val bookAuthor: String = "",
    /** By category; one group without a title when [grouped] is off. */
    val groups: List<RecipeGroup> = emptyList(),
    val grouped: Boolean = true,
    val totalCount: Int = 0,
    val availableCategories: List<String> = emptyList(),
    val availableTags: List<String> = emptyList(),
    val availableUtensils: List<String> = emptyList(),
    val availableIngredients: List<String> = emptyList(),
    /** Country codes of the origins the recipes have, for the origin filter. */
    val availableOrigins: List<String> = emptyList(),
    /** Book installed from a pack (see RecipeBook.isPack): not sent as a file, never recalculated. */
    val isPackBook: Boolean = false,
    /**
     * A pack or a book locked by the server (see RecipeBook.isLocked): read-only, recipes cannot
     * be added, edited, moved or deleted.
     */
    val isLockedBook: Boolean = false,
    /** Locked by the server's admin (see RecipeBook.readOnly): said with a notice at the top. */
    val isReadOnlyBook: Boolean = false,
    /** The book is pinned to the top of the books list. */
    val isPinned: Boolean = false
)

private data class FilterOptions(
    val categories: List<CategoryEntity>,
    val tags: List<TagEntity>,
    val utensils: List<UtensilEntity>,
    val ingredientNames: List<String>
)

private data class RecipeListBase(
    val recipes: List<Recipe>,
    val filter: RecipeFilter,
    val options: FilterOptions
)

class RecipeListViewModel(
    private val repository: RecipeRepository,
    val bookId: Long,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _filter = MutableStateFlow(RecipeFilter())
    val filter: StateFlow<RecipeFilter> = _filter

    val viewMode: StateFlow<RecipeListViewMode> = settingsRepository.observeRecipeListViewMode()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), RecipeListViewMode.NORMAL)

    fun setViewMode(mode: RecipeListViewMode) {
        viewModelScope.launch { settingsRepository.setRecipeListViewMode(mode) }
    }

    fun setByCategory(grouped: Boolean) {
        viewModelScope.launch { settingsRepository.setRecipesByCategory(grouped) }
    }

    /** Categories collapsed by the user in this book, remembered between sessions. */
    val collapsedCategories: StateFlow<Set<String>> = settingsRepository.observeCollapsedCategories(bookId)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    fun toggleCategory(categoryName: String) {
        val current = collapsedCategories.value
        setCollapsed(if (categoryName in current) current - categoryName else current + categoryName)
    }

    fun collapseAllCategories() = setCollapsed(uiState.value.groups.map { it.categoryName }.toSet())

    fun expandAllCategories() = setCollapsed(emptySet())

    private fun setCollapsed(categories: Set<String>) {
        viewModelScope.launch { settingsRepository.setCollapsedCategories(bookId, categories) }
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

    /** Deletes the selection; "Undo" is offered for a while (see PendingDeletions). */
    fun deleteSelected() {
        val ids = _selectedIds.value
        if (ids.isEmpty()) return
        _selectedIds.value = emptySet()
        repository.deleteRecipesWithUndo(
            ids,
            if (ids.size == 1) L10n.str(R.string.recipe_deleted) else L10n.str(R.string.recipes_deleted_n, ids.size)
        )
    }

    /**
     * A "Share" option for the selection: one recipe offers every option (see
     * FileExports.shareRecipeAs); several, a PDF or a copy.
     */
    fun shareSelectedAs(context: Context, action: ShareAction, accent: Int) {
        viewModelScope.launch {
            val ids = _selectedIds.value
            val book = repository.books.getRecipeBookOnce(bookId)
            val recipes = repository.getRecipesForBookOnce(bookId).filter { it.id in ids }
            if (recipes.isEmpty()) return@launch
            val started = when {
                recipes.size == 1 -> FileExports.shareRecipeAs(context, recipes.single(), action, accent)
                action == ShareAction.PDF -> FileExports.exportSelection(context, L10n.str(R.string.file_name_selected_recipes), book, recipes, ExportFormat.PDF)
                action == ShareAction.SAVE_COPY -> FileExports.exportSelection(context, L10n.str(R.string.file_name_selected_recipes), book, recipes, ExportFormat.MIGA_FILE)
                else -> return@launch
            }
            if (!started) {
                Toast.makeText(context, L10n.str(R.string.pdf_already_running), Toast.LENGTH_SHORT).show()
                return@launch
            }
            _selectedIds.value = emptySet()
        }
    }

    // --- Bulk editing of the selected recipes ---

    fun selectAll() {
        _selectedIds.value = uiState.value.groups.flatMap { group -> group.recipes.map { it.id } }.toSet()
    }

    /** Books recipes can be moved or copied to: all except this one and packs (read-only). */
    val targetBooks: StateFlow<List<RecipeBookSummary>> = repository.books.observeRecipeBooks()
        .map { books -> books.filter { it.id != bookId && it.acceptsRecipes } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val categoryNames: StateFlow<List<String>> = repository.observeCategories()
        .map { categories -> categories.map { it.name } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /**
     * Whether "Recalculate health and nutrition" can be offered: AI on and at least one of the two
     * enabled.
     */
    val aiRecalculationAvailable: StateFlow<Boolean> = combine(
        settingsRepository.observeAiReady(),
        settingsRepository.observeAiHealthEnabled(),
        settingsRepository.observeAiNutritionEnabled()
    ) { ready, health, nutrition -> ready && (health || nutrition) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private suspend fun takeSelectedRecipes(): List<Recipe> {
        val ids = _selectedIds.value
        _selectedIds.value = emptySet()
        return repository.getRecipesForBookOnce(bookId).filter { it.id in ids }
    }

    /**
     * Applies [transform] to every selected recipe and saves it through the normal path (sync
     * included).
     */
    private fun updateSelected(onMessage: (String) -> Unit, transform: (RecipeDraft) -> RecipeDraft) {
        viewModelScope.launch {
            val recipes = takeSelectedRecipes()
            recipes.forEach { repository.saveRecipe(transform(it.toDraft())) }
            onMessage(L10n.plural(R.plurals.bulk_updated_n, recipes.size))
        }
    }

    fun bulkSetCategory(categoryName: String?, onMessage: (String) -> Unit) =
        updateSelected(onMessage) { it.copy(categoryName = categoryName?.trim()?.takeIf { name -> name.isNotEmpty() }) }

    fun bulkSetDifficulty(difficulty: Difficulty, onMessage: (String) -> Unit) =
        updateSelected(onMessage) { it.copy(difficulty = difficulty) }

    /**
     * Changes the servings. With [scaleIngredients] the quantities are rescaled so the recipe still
     * adds up.
     */
    fun bulkSetServings(servings: Int, scaleIngredients: Boolean, onMessage: (String) -> Unit) =
        updateSelected(onMessage) { draft ->
            val factor = servings.toDouble() / draft.servings.coerceAtLeast(1)
            draft.copy(
                servings = servings,
                ingredientGroups = if (!scaleIngredients || factor == 1.0) draft.ingredientGroups else draft.ingredientGroups.map { group ->
                    group.copy(ingredients = group.ingredients.map { ingredient -> ingredient.copy(quantity = ingredient.quantity?.let { roundQuantity(it * factor) }) })
                }
            )
        }

    fun bulkSetSource(source: String, onMessage: (String) -> Unit) =
        updateSelected(onMessage) { it.copy(source = source.trim()) }

    fun bulkSetFavorite(favorite: Boolean, onMessage: (String) -> Unit) {
        viewModelScope.launch {
            val recipes = takeSelectedRecipes()
            recipes.forEach { repository.toggleFavorite(it.id, favorite) }
            onMessage(L10n.plural(R.plurals.bulk_updated_n, recipes.size))
        }
    }

    fun bulkMoveTo(targetBookId: Long, onMessage: (String) -> Unit) {
        viewModelScope.launch {
            val recipes = takeSelectedRecipes()
            recipes.forEach { repository.moveRecipeToBook(it.id, targetBookId) }
            onMessage(L10n.plural(R.plurals.bulk_moved_n, recipes.size))
        }
    }

    /**
     * Copies the recipes to another book as new recipes with their own photo copies, so deleting
     * one never leaves the other without a photo.
     */
    fun bulkCopyTo(context: Context, targetBookId: Long, onMessage: (String) -> Unit) {
        viewModelScope.launch {
            val recipes = takeSelectedRecipes()
            recipes.forEach { repository.copyRecipeToBook(context, it, targetBookId) }
            onMessage(L10n.plural(R.plurals.bulk_copied_n, recipes.size))
        }
    }

    fun bulkAddToShoppingList(onMessage: (String) -> Unit) {
        viewModelScope.launch {
            val recipes = takeSelectedRecipes()
            repository.shopping.addIngredientsToShoppingList(recipes.flatMap { recipe -> recipe.ingredientGroups.flatMap { it.ingredients } })
            onMessage(L10n.plural(R.plurals.bulk_added_to_shopping_n, recipes.size))
        }
    }

    /**
     * Recalculates with AI the health rating and/or nutrition (as enabled in Settings) of the
     * selected recipes.
     */
    fun bulkRecalculateAi(onMessage: (String) -> Unit) {
        viewModelScope.launch {
            // Pack recipes come with fixed values and are never recalculated; nor are locked books.
            if (repository.books.getRecipeBookOnce(bookId)?.isLocked == true) return@launch
            val recipes = takeSelectedRecipes()
            if (settingsRepository.aiCandidates().isEmpty()) {
                onMessage(L10n.str(R.string.ai_no_provider))
                return@launch
            }
            val doHealth = settingsRepository.observeAiHealthEnabled().first()
            val doNutrition = settingsRepository.observeAiNutritionEnabled().first()
            onMessage(L10n.plural(R.plurals.bulk_ai_started_n, recipes.size))
            var failed = 0
            AiKeepAlive.hold(L10n.str(R.string.ai_task_bulk_analysis)) {
                recipes.forEachIndexed { index, recipe ->
                    progress(index + 1, recipes.size)
                    val ingredientsText = recipeIngredientsText(recipe)
                    val stepsText = recipeStepsText(recipe)
                    if (doHealth) {
                        val result = settingsRepository.runAi<RecipeHealthResult>(
                            errorOf = { (it as? RecipeHealthResult.Error)?.reason },
                            error = { RecipeHealthResult.Error(it) }
                        ) { ai -> ai.analyzeHealthiness(ingredientsText, stepsText) }
                        if (result is RecipeHealthResult.Success) {
                            val fingerprint = repository.computeHealthFingerprint(recipe.ingredientGroups, recipe.stepGroups)
                            repository.saveHealthRating(recipe.id, result.colorLevel, result.description, fingerprint, System.currentTimeMillis())
                        } else {
                            failed++
                        }
                    }
                    if (doNutrition) {
                        val result = settingsRepository.runAi<RecipeNutritionResult>(
                            errorOf = { (it as? RecipeNutritionResult.Error)?.reason },
                            error = { RecipeNutritionResult.Error(it) }
                        ) { ai -> ai.analyzeNutrition(ingredientsText, stepsText, recipe.servings) }
                        if (result is RecipeNutritionResult.Success) {
                            val fingerprint = repository.computeNutritionFingerprint(recipe.ingredientGroups, recipe.stepGroups)
                            repository.saveNutritionInfo(
                                recipe.id, result.caloriesPerServing, result.proteinGrams, result.carbsGrams, result.fatGrams,
                                fingerprint, System.currentTimeMillis()
                            )
                        } else {
                            failed++
                        }
                    }
                }
            }
            val summary = if (failed == 0) {
                L10n.plural(R.plurals.bulk_ai_done_n, recipes.size)
            } else {
                L10n.plural(R.plurals.bulk_ai_done_with_errors, recipes.size, recipes.size, L10n.plural(R.plurals.errors_n, failed))
            }
            onMessage(summary)
            AiKeepAlive.announceIfInBackground(summary)
        }
    }

    /** A file with several recipes waiting for the user to choose where they go (see [confirmCollectionImport]). */
    private val _pendingCollection = MutableStateFlow<RecipeImportResult.Collection?>(null)
    val pendingCollection: StateFlow<RecipeImportResult.Collection?> = _pendingCollection

    /**
     * Imports a Miga file: one recipe goes straight into this book; an exported book or selection
     * asks first whether to add its recipes here, to another book or as a new book.
     */
    fun importRecipeFile(context: Context, uri: Uri, onMessage: (String) -> Unit) {
        viewModelScope.launch {
            when (val result = RecipeExporter.importRecipe(context, uri)) {
                is RecipeImportResult.Success -> {
                    val recipeId = repository.saveRecipe(result.recipe.toDraft(bookId, result.photos))
                    RecipeExporter.applyHealthFromImport(repository, recipeId, result.recipe.health)
                    RecipeExporter.applyJournalFromImport(repository, recipeId, result.recipe.journal)
                    if (result.recipe.rating != null) repository.setRating(recipeId, result.recipe.rating)
                    onMessage(L10n.str(R.string.recipe_imported))
                }
                is RecipeImportResult.Collection -> {
                    if (result.parsed.dto.recipes.size == 1) {
                        importCollection(context, result, bookId, onMessage)
                    } else {
                        _pendingCollection.value = result
                    }
                }
                is RecipeImportResult.Error -> onMessage(L10n.str(R.string.couldnt_import_x, result.reason))
            }
        }
    }

    /** [targetBookId] null imports the recipes as their own book. */
    fun confirmCollectionImport(context: Context, targetBookId: Long?, onMessage: (String) -> Unit) {
        val collection = _pendingCollection.value ?: return
        _pendingCollection.value = null
        viewModelScope.launch { importCollection(context, collection, targetBookId, onMessage) }
    }

    fun dismissCollectionImport() {
        _pendingCollection.value = null
    }

    private suspend fun importCollection(
        context: Context,
        collection: RecipeImportResult.Collection,
        targetBookId: Long?,
        onMessage: (String) -> Unit
    ) {
        when (val result = RecipeExporter.importParsedLibrary(context, collection.parsed, repository, targetBookId)) {
            is LibraryImportResult.Success -> onMessage(L10n.str(R.string.imported_n_recipes, result.count))
            is LibraryImportResult.Error -> onMessage(L10n.str(R.string.couldnt_import_x, result.reason))
        }
    }

    private val filterOptions = combine(
        repository.observeCategories(),
        repository.observeTags(),
        repository.observeUtensils(),
        repository.observeIngredientNames()
    ) { categories, tags, utensils, ingredientNames -> FilterOptions(categories, tags, utensils, ingredientNames) }

    private val base = combine(
        repository.observeRecipesForBook(bookId),
        _filter,
        filterOptions
    ) { recipes, filter, options -> RecipeListBase(recipes, filter, options) }

    init {
        // Searches start with the user's health conditions (Settings > Health); they can be removed.
        viewModelScope.launch {
            val health = settingsRepository.observeHealthPrefs().first()
            _filter.update { it.withHealthDefaults(health) }
        }
    }

    val uiState: StateFlow<RecipeListUiState> = combine(
        base,
        repository.books.observeRecipeBook(bookId),
        settingsRepository.observeHealthPrefs().map { it.listWarnings },
        settingsRepository.observeRecipesByCategory()
    ) { data, book, warnings, grouped ->
        RecipeListUiState(
            isLoading = false,
            bookName = book?.name.orEmpty(),
            bookDescription = book?.description.orEmpty(),
            bookAuthor = book?.author.orEmpty(),
            groups = buildGroups(data.recipes, data.filter, warnings, grouped),
            grouped = grouped,
            totalCount = data.recipes.size,
            availableCategories = data.options.categories.map { it.name },
            availableTags = data.options.tags.map { it.name },
            availableUtensils = data.options.utensils.map { it.name },
            availableIngredients = data.options.ingredientNames,
            availableOrigins = data.recipes.mapNotNull { it.originCountry }.distinct(),
            isPackBook = book?.isPack == true,
            isLockedBook = book?.isLocked == true,
            isReadOnlyBook = book?.readOnly == true,
            isPinned = book?.isPinned == true
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), RecipeListUiState())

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
                onlyFavorites = false
            ).withoutStatsConditions()
        }
    }

    fun toggleFavorite(id: Long, current: Boolean) {
        viewModelScope.launch { repository.toggleFavorite(id, !current) }
    }

    /** A "Share" option for the whole book (see FileExports.shareBooksAs). */
    fun shareBookAs(context: Context, action: ShareAction) {
        viewModelScope.launch {
            val book = repository.books.getRecipeBookOnce(bookId) ?: return@launch
            if (!FileExports.shareBooksAs(context, listOf(book), action) { repository.getRecipesForBookOnce(bookId) }) {
                Toast.makeText(context, L10n.str(R.string.pdf_already_running), Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun togglePinned() {
        viewModelScope.launch { repository.books.setRecipeBookPinned(bookId, !uiState.value.isPinned) }
    }

    private fun buildGroups(recipes: List<Recipe>, filter: RecipeFilter, warnings: Set<Allergen>, grouped: Boolean): List<RecipeGroup> {
        val matches = recipes.applyFilter(filter)
        if (!grouped) {
            return if (matches.isEmpty()) emptyList()
            else listOf(RecipeGroup("", matches.map { it.toSummary().copy(warnAllergens = it.allergenWarnings(warnings)) }))
        }
        return matches
            .groupBy { it.categoryName ?: UNCATEGORIZED_CATEGORY_LABEL }
            .toSortedMap(compareBy { if (it == UNCATEGORIZED_CATEGORY_LABEL) "￿" else it.lowercase() })
            .map { (category, recipesInGroup) ->
                RecipeGroup(category, recipesInGroup.map { it.toSummary().copy(warnAllergens = it.allergenWarnings(warnings)) })
            }
    }
}

/** Rounds a rescaled quantity to something sensible for a recipe (at most 2 decimals). */
internal fun roundQuantity(value: Double): Double = kotlin.math.round(value * 100) / 100
