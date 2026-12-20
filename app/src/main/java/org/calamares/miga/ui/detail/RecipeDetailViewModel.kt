package org.calamares.miga.ui.detail

import org.calamares.miga.data.tips.ImportedTip
import org.calamares.miga.data.sync.ServerBookActionResult
import org.calamares.miga.data.sync.ServerBookActions
import org.calamares.miga.data.tips.CookingTip
import org.calamares.miga.data.polish.PolishSource
import org.calamares.miga.data.polish.withPolish
import org.calamares.miga.data.ai.recipeIngredientsText
import org.calamares.miga.data.ai.recipeStepsText
import org.calamares.miga.data.repository.copyRecipeToBook
import android.content.Context
import org.calamares.miga.ui.navigation.Destinations
import org.calamares.miga.R
import org.calamares.miga.L10n
import org.calamares.miga.data.health.HealthPrefs
import org.calamares.miga.data.health.PortionPlan
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.Job
import org.calamares.miga.data.ai.AiJobState
import org.calamares.miga.data.ai.AiJobs
import org.calamares.miga.data.ai.aiCandidates
import org.calamares.miga.data.ai.runAi
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import org.calamares.miga.data.health.RecipeHealthResult
import org.calamares.miga.data.health.analyzeHealthiness
import org.calamares.miga.data.local.SettingsRepository
import org.calamares.miga.data.model.Recipe
import org.calamares.miga.data.ai.KnownLabels
import org.calamares.miga.data.vision.categoryByDish
import org.calamares.miga.data.search.SocialPostRecipe
import org.calamares.miga.data.model.RecipeBookSummary
import org.calamares.miga.data.nutrition.RecipeNutritionResult
import org.calamares.miga.data.nutrition.analyzeNutrition
import org.calamares.miga.data.model.toDraft
import org.calamares.miga.data.polish.PolishedRecipe
import org.calamares.miga.data.polish.RecipePolishResult
import org.calamares.miga.data.polish.polishRecipe
import org.calamares.miga.data.repository.RecipeRepository
import org.calamares.miga.data.substitution.IngredientSubstitution
import org.calamares.miga.data.substitution.SubstitutionResult
import org.calamares.miga.data.substitution.suggestSubstitutes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import org.calamares.miga.ui.online.OnlineRecipeSource
import org.calamares.miga.ui.online.OnlineRecipeStatus

/**
 * Health rating of the recipe on screen. Saved values are always shown, with or without the
 * assistant; [NotConfigured] means there is none and the assistant is not available, [PackPending]
 * a pack recipe without values yet (installed before packs carried them).
 */
sealed interface HealthState {
    data object Idle : HealthState
    data object Loading : HealthState
    data object Loaded : HealthState
    data object NotConfigured : HealthState
    data object PackPending : HealthState
    data class Error(val reason: String) : HealthState
}

sealed interface NutritionState {
    data object Idle : NutritionState
    data object Loading : NutritionState
    data object Loaded : NutritionState
    data object NotConfigured : NutritionState
    data object PackPending : NutritionState
    data class Error(val reason: String) : NutritionState
}

/**
 * State of the "substitute ingredient" dialog (see RecipeDetailScreen). Unlike [HealthState] and
 * [NutritionState] nothing is cached: every [ingredientName] triggers a new request.
 */
sealed interface SubstitutionDialogState {
    data object Hidden : SubstitutionDialogState
    data class Loading(val ingredientName: String) : SubstitutionDialogState
    data class Loaded(val ingredientName: String, val substitutions: List<IngredientSubstitution>) : SubstitutionDialogState
    data class NotConfigured(val ingredientName: String) : SubstitutionDialogState
    data class Error(val ingredientName: String, val reason: String) : SubstitutionDialogState
}

/** "Improve texts with AI": the request, then the result to review before it is saved. */
sealed interface PolishState {
    data object Hidden : PolishState
    data object Loading : PolishState
    data object NotConfigured : PolishState
    data class Error(val reason: String) : PolishState
    data class Ready(val polished: PolishedRecipe) : PolishState
}

/**
 * The recipe page. With [online] it shows a recipe of an online book (see OnlineRecipeSource):
 * read-only, nothing is saved to the recipe; favourite and rating are kept by recipe uid, and the
 * assistant's analyses are only those the server has.
 */
class RecipeDetailViewModel(
    private val repository: RecipeRepository,
    private val recipeId: Long,
    private val settingsRepository: SettingsRepository,
    private val online: OnlineRecipeSource? = null
) : ViewModel() {

    val recipe: StateFlow<Recipe?> = (online?.recipe ?: repository.observeRecipe(recipeId))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** A recipe of an online book: no editing, moving, deleting nor journal. */
    val isOnline: Boolean get() = online != null

    val onlineStatus: StateFlow<OnlineRecipeStatus> = (online?.status ?: flowOf(OnlineRecipeStatus.Ready(fromCache = false)))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), OnlineRecipeStatus.Loading)

    /** "Download to use offline" is on for this online recipe. */
    val onlinePinned: StateFlow<Boolean> = (online?.pinned ?: flowOf(false))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    init {
        online?.let { source -> viewModelScope.launch { source.load() } }
    }

    fun retryOnline() {
        online?.let { source -> viewModelScope.launch { source.load() } }
    }

    fun setOnlinePinned(pinned: Boolean) {
        online?.let { source -> viewModelScope.launch { source.setPinned(pinned) } }
    }

    val ttsVoiceName: StateFlow<String?> = settingsRepository.observeTtsVoiceName()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Ids of the cooking tips the user has saved, for the recipe's tips. */
    val savedTips: StateFlow<Set<String>> = settingsRepository.observeSavedTips()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    fun setTipSaved(id: String, saved: Boolean) {
        viewModelScope.launch { settingsRepository.setTipSaved(id, saved) }
    }

    /** Adds one of the recipe's own tips to the tips library, as an imported tip. */
    fun addOwnTipToLibrary(tip: CookingTip, recipe: Recipe) {
        viewModelScope.launch {
            settingsRepository.addImportedTip(
                ImportedTip.create(tip.category.name, tip.title, tip.body, emptyList(), recipe.source.ifBlank { recipe.name })
            )
        }
    }

    val recipeBooks: StateFlow<List<RecipeBookSummary>> = repository.books.observeRecipeBooks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _healthState = MutableStateFlow<HealthState>(HealthState.Idle)
    val healthState: StateFlow<HealthState> = _healthState
    private var healthCheckStarted = false

    private val _nutritionState = MutableStateFlow<NutritionState>(NutritionState.Idle)
    val nutritionState: StateFlow<NutritionState> = _nutritionState
    private var nutritionCheckStarted = false

    /**
     * Whether the saved health and nutrition values can be recalculated: the assistant is ready and
     * the recipe is not from a pack (pack values are fixed and come with the pack) or a locked book.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val canRecalculateAnalysis: StateFlow<Boolean> = combine(
        settingsRepository.observeAiReady(),
        recipe.filterNotNull().map { it.recipeBookId }.distinctUntilChanged()
            .flatMapLatest { bookId -> repository.books.observeRecipeBook(bookId) }
            .map { it?.isLocked == true }
    ) { ready, locked -> ready && !locked && online == null }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    /** Allergens and coeliac settings (Settings > Health). */
    val healthPrefs: StateFlow<HealthPrefs> = settingsRepository.observeHealthPrefs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HealthPrefs())

    /** The user's portion plan when they count carbohydrates and have one; null otherwise. */
    val portionPlan: StateFlow<PortionPlan?> = combine(
        settingsRepository.observeCarbCountingEnabled(),
        settingsRepository.observePortionPlan()
    ) { enabled, plan -> plan.takeIf { enabled && !it.isEmpty } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Grams in a carbohydrate portion when the user counts them (Settings), or null. */
    val carbPortionGrams: StateFlow<Int?> = combine(
        settingsRepository.observeCarbCountingEnabled(),
        settingsRepository.observeCarbPortionGrams()
    ) { enabled, grams -> grams.takeIf { enabled } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Pack recipes and those of books locked by the server keep the values they came with. */
    private suspend fun isPackRecipe(recipe: Recipe): Boolean = repository.books.getRecipeBookOnce(recipe.recipeBookId)?.isLocked == true

    /**
     * Shows the saved health rating, or creates it with the assistant when there is none. Values
     * are never regenerated just by opening the recipe ([recalculateAnalysis] does it on request),
     * and pack recipes are never sent to the assistant.
     */
    fun fetchHealthinessIfNeeded() {
        if (healthCheckStarted) return
        healthCheckStarted = true
        viewModelScope.launch {
            val current = recipe.filterNotNull().first()
            _healthState.value = when {
                current.healthRating != null -> HealthState.Loaded
                // An online recipe shows the server's analysis only: nothing can be saved to it.
                online != null -> HealthState.Idle
                isPackRecipe(current) -> HealthState.PackPending
                !settingsRepository.observeAiReady().first() -> HealthState.NotConfigured
                // Automatic rating turned off in Settings: nothing is created or shown.
                !settingsRepository.observeAiHealthEnabled().first() -> HealthState.Idle
                else -> generateHealth(current)
            }
        }
    }

    fun retryHealthCheck() {
        healthCheckStarted = false
        fetchHealthinessIfNeeded()
    }

    /** Shows the saved nutrition estimate, or creates it; same rules as [fetchHealthinessIfNeeded]. */
    fun fetchNutritionIfNeeded() {
        if (nutritionCheckStarted) return
        nutritionCheckStarted = true
        viewModelScope.launch {
            val current = recipe.filterNotNull().first()
            _nutritionState.value = when {
                current.nutritionInfo != null -> NutritionState.Loaded
                online != null -> NutritionState.Idle
                isPackRecipe(current) -> NutritionState.PackPending
                !settingsRepository.observeAiReady().first() -> NutritionState.NotConfigured
                !settingsRepository.observeAiNutritionEnabled().first() -> NutritionState.Idle
                else -> generateNutrition(current)
            }
        }
    }

    fun retryNutritionCheck() {
        nutritionCheckStarted = false
        fetchNutritionIfNeeded()
    }

    /** Recreates the saved health rating and nutrition estimate with the assistant, on request. */
    fun recalculateAnalysis() {
        viewModelScope.launch {
            val current = recipe.filterNotNull().first()
            if (!canRecalculateAnalysis.value || isPackRecipe(current)) return@launch
            launch { _healthState.value = generateHealth(current) }
            launch { _nutritionState.value = generateNutrition(current) }
        }
    }

    private suspend fun generateHealth(current: Recipe): HealthState {
        _healthState.value = HealthState.Loading
        val result = settingsRepository.runAi<RecipeHealthResult>(
            errorOf = { (it as? RecipeHealthResult.Error)?.reason },
            error = { RecipeHealthResult.Error(it) }
        ) { ai -> ai.analyzeHealthiness(recipeIngredientsText(current), recipeStepsText(current)) }
        return when (result) {
            null -> HealthState.NotConfigured
            is RecipeHealthResult.Success -> {
                val fingerprint = repository.computeHealthFingerprint(current.ingredientGroups, current.stepGroups)
                repository.saveHealthRating(current.id, result.colorLevel, result.description, fingerprint, System.currentTimeMillis())
                HealthState.Loaded
            }
            is RecipeHealthResult.Error -> HealthState.Error(result.reason)
        }
    }

    private suspend fun generateNutrition(current: Recipe): NutritionState {
        _nutritionState.value = NutritionState.Loading
        val result = settingsRepository.runAi<RecipeNutritionResult>(
            errorOf = { (it as? RecipeNutritionResult.Error)?.reason },
            error = { RecipeNutritionResult.Error(it) }
        ) { ai -> ai.analyzeNutrition(recipeIngredientsText(current), recipeStepsText(current), current.servings) }
        return when (result) {
            null -> NutritionState.NotConfigured
            is RecipeNutritionResult.Success -> {
                val fingerprint = repository.computeNutritionFingerprint(current.ingredientGroups, current.stepGroups)
                repository.saveNutritionInfo(
                    current.id, result.caloriesPerServing, result.proteinGrams, result.carbsGrams, result.fatGrams,
                    fingerprint, System.currentTimeMillis()
                )
                NutritionState.Loaded
            }
            is RecipeNutritionResult.Error -> NutritionState.Error(result.reason)
        }
    }

    private val _substitutionDialogState = MutableStateFlow<SubstitutionDialogState>(SubstitutionDialogState.Hidden)
    val substitutionDialogState: StateFlow<SubstitutionDialogState> = _substitutionDialogState

    /**
     * Asks the AI for substitutes for [ingredientName], without caching. Opens the result dialog
     * (see RecipeDetailScreen).
     */
    fun findSubstitutesFor(ingredientName: String) {
        substitutionJob?.cancel()
        substitutionJob = viewModelScope.launch {
            _substitutionDialogState.value = SubstitutionDialogState.Loading(ingredientName)
            val current = recipe.filterNotNull().first()
            val result = settingsRepository.runAi<SubstitutionResult>(
                errorOf = { (it as? SubstitutionResult.Error)?.reason },
                error = { SubstitutionResult.Error(it) }
            ) { ai -> ai.suggestSubstitutes(ingredientName, current.name) }
            when (result) {
                null -> _substitutionDialogState.value = SubstitutionDialogState.NotConfigured(ingredientName)
                is SubstitutionResult.Success ->
                    _substitutionDialogState.value = SubstitutionDialogState.Loaded(ingredientName, result.substitutions)
                is SubstitutionResult.Error ->
                    _substitutionDialogState.value = SubstitutionDialogState.Error(ingredientName, result.reason)
            }
        }
    }

    /** Closing the dialog stops a search still running: nothing would show its answer. */
    fun dismissSubstitutionDialog() {
        substitutionJob?.cancel()
        substitutionJob = null
        _substitutionDialogState.value = SubstitutionDialogState.Hidden
    }

    private var substitutionJob: Job? = null

    /**
     * The improvement runs in AiJobs, not here: leaving the recipe (or the app) does not stop it,
     * and coming back shows its result. [polishVisible] is whether its progress is on screen.
     */
    private val polishKey = "polish:$recipeId"
    private val polishVisible = MutableStateFlow(false)

    val polishState: StateFlow<PolishState> = combine(AiJobs.observe<RecipePolishResult?>(polishKey), polishVisible) { job, visible ->
        when (job) {
            null -> PolishState.Hidden
            AiJobState.Running -> if (visible) PolishState.Loading else PolishState.Hidden
            is AiJobState.Finished -> when (val result = job.result) {
                null -> PolishState.NotConfigured
                is RecipePolishResult.Success -> PolishState.Ready(result.polished)
                is RecipePolishResult.Error -> PolishState.Error(result.reason)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PolishState.Hidden)

    /** Running with its progress hidden: the menu offers to show it again. */
    val polishInBackground: StateFlow<Boolean> = combine(AiJobs.observe<RecipePolishResult?>(polishKey), polishVisible) { job, visible ->
        job == AiJobState.Running && !visible
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    /** The recipe as it was before the last improvement applied, for "Undo". */
    private var beforePolish: Recipe? = null

    fun polishRecipe() {
        showPolishProgress()
        viewModelScope.launch {
            val current = recipe.filterNotNull().first()
            AiJobs.start(
                key = polishKey,
                openRoute = Destinations.detail(recipeId),
                doneMessage = { result: RecipePolishResult? ->
                    when (result) {
                        is RecipePolishResult.Success -> L10n.str(R.string.polish_ready_x, current.name)
                        is RecipePolishResult.Error -> L10n.str(R.string.polish_failed_x, current.name)
                        null -> null
                    }
                }
            ) {
                // The source is read again to complete what the recipe lacks (tips, questions, times).
                val source = PolishSource.read(current.source)
                settingsRepository.runAi<RecipePolishResult>(
                    errorOf = { (it as? RecipePolishResult.Error)?.reason },
                    error = { RecipePolishResult.Error(it) }
                ) { ai -> ai.polishRecipe(current, source) }
            }
        }
    }

    fun showPolishProgress() {
        polishVisible.value = true
        AiJobs.watch(polishKey, true)
    }

    /** "Continue in the background": the work goes on and a notification says when it is ready. */
    fun hidePolishProgress() {
        polishVisible.value = false
        AiJobs.watch(polishKey, false)
    }

    fun cancelPolish() {
        AiJobs.cancel(polishKey)
        hidePolishProgress()
    }

    /** Saves the improved texts; the rest of the recipe (photos, tags, rating...) is kept. */
    fun applyPolish(onApplied: () -> Unit) {
        val ready = polishState.value as? PolishState.Ready ?: return
        val current = recipe.value ?: return
        dismissPolish()
        viewModelScope.launch {
            beforePolish = current
            val polished = ready.polished
            val categories = repository.observeCategories().first().map { it.name }
            repository.saveRecipe(
                current.toDraft().withPolish(polished).copy(categoryName = categoryAfterRename(current, polished.name, categories))
            )
            onApplied()
        }
    }

    /**
     * When the polish renames a recipe, the category follows the new name if it came from the old
     * one: the old name suggests it, or the old name was a social media caption, whose category
     * was guessed from a sentence ("Hoy te enseño… ternera…" once read as a drink). Otherwise,
     * or when the new name gives no clue, the category stays.
     */
    private fun categoryAfterRename(current: Recipe, newName: String, categories: List<String>): String? {
        val category = current.categoryName ?: return null
        if (newName == current.name) return category
        val known = KnownLabels(categories, emptyList())
        val ingredients = current.ingredientGroups.flatMap { group -> group.ingredients.map { it.name } }
        val wasCaption = SocialPostRecipe.dishTitle(current.name) != current.name.trim()
        if (!wasCaption && categoryByDish(current.name, ingredients, known) != category) return category
        return categoryByDish(newName, ingredients, known) ?: category
    }

    fun undoPolish() {
        val previous = beforePolish ?: return
        beforePolish = null
        viewModelScope.launch { repository.saveRecipe(previous.toDraft()) }
    }

    /** Closes the result (discarded, or an error read): the job is forgotten. */
    fun dismissPolish() {
        AiJobs.clear(polishKey)
        hidePolishProgress()
    }

    override fun onCleared() {
        // The job goes on without this screen; its end is then notified.
        AiJobs.watch(polishKey, false)
    }

    fun toggleFavorite() {
        val current = recipe.value ?: return
        viewModelScope.launch {
            if (online != null) online.setFavorite(!current.isFavorite) else repository.toggleFavorite(current.id, !current.isFavorite)
        }
    }

    /** Tapping the star that is already set clears the rating. */
    fun setRating(stars: Int) {
        val current = recipe.value ?: return
        val newRating = if (current.rating == stars) null else stars
        viewModelScope.launch { if (online != null) online.setRating(newRating) else repository.setRating(current.id, newRating) }
    }

    fun addJournalNote(text: String) {
        viewModelScope.launch { repository.addRecipeNote(recipeId, text) }
    }

    fun editJournalNote(id: Long, text: String) {
        viewModelScope.launch { repository.updateRecipeNote(id, text) }
    }

    fun deleteJournalNote(id: Long) {
        viewModelScope.launch { repository.deleteRecipeNote(id) }
    }

    fun markCooked() {
        if (online != null) return // not stored on this phone
        viewModelScope.launch { repository.markCooked(recipeId) }
    }

    fun moveToBook(newBookId: Long) {
        viewModelScope.launch { repository.moveRecipeToBook(recipeId, newBookId) }
    }

    /** A copy in [targetBookId] (with its own photos): how a pack recipe goes into one's own book. */
    fun copyToBook(context: Context, targetBookId: Long) {
        val current = recipe.value ?: return
        viewModelScope.launch { repository.copyRecipeToBook(context, current, targetBookId) }
    }

    /** "Download the book" from an online recipe: the whole book comes to the phone. */
    fun downloadOnlineBook(context: Context, onDone: (String) -> Unit) {
        val source = online ?: return
        val appContext = context.applicationContext
        viewModelScope.launch {
            val book = repository.books.getRecipeBookOnce(source.bookId) ?: return@launch
            val connectionId = book.syncConnectionId ?: return@launch
            onDone(
                when (val result = ServerBookActions(repository).download(appContext, connectionId, book.uid)) {
                    ServerBookActionResult.Done -> L10n.str(R.string.server_book_downloaded_x, book.name)
                    is ServerBookActionResult.Failed -> L10n.str(R.string.server_books_not_saved, result.reason)
                }
            )
        }
    }

    fun addIngredientsToShoppingList() {
        val current = recipe.value ?: return
        viewModelScope.launch { repository.shopping.addIngredientsToShoppingList(current.ingredientGroups.flatMap { it.ingredients }) }
    }

    /** Leaves the recipe at once; the screen behind offers "Undo" for a while (see PendingDeletions). */
    fun deleteRecipe(onDeleted: () -> Unit) {
        repository.deleteRecipesWithUndo(setOf(recipeId), L10n.str(R.string.recipe_deleted))
        onDeleted()
    }
}
