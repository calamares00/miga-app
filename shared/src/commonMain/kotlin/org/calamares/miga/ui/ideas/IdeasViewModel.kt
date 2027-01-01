package org.calamares.miga.ui.ideas

import kotlinx.datetime.number
import org.calamares.miga.data.support.localNow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.data.ai.AiKeepAlive
import org.calamares.miga.data.ai.AiProgress
import org.calamares.miga.data.ai.AiProgressReporter
import org.calamares.miga.data.ai.runAi
import org.calamares.miga.data.ideas.IdeasAnswer
import org.calamares.miga.data.ideas.IdeasDish
import org.calamares.miga.data.ideas.IdeasFilters
import org.calamares.miga.data.ideas.IdeasMeal
import org.calamares.miga.data.ideas.IdeasStyle
import org.calamares.miga.data.ideas.IdeasResult
import org.calamares.miga.data.ideas.IdeasTurn
import org.calamares.miga.data.ideas.MAX_IDEAS_QUESTION_CHARS
import org.calamares.miga.data.ideas.FIRST_ONLINE_IDEA_ID
import org.calamares.miga.data.ideas.OnlineIdeaMatch
import org.calamares.miga.data.ideas.OnlineIdeaRecipe
import org.calamares.miga.data.ideas.askIdeas
import org.calamares.miga.data.ideas.findOnlineIdeas
import org.calamares.miga.data.ideas.onlineIdeasLimit
import org.calamares.miga.data.ideas.questionWords
import org.calamares.miga.data.sync.OnlinePhotoSize
import org.calamares.miga.data.sync.OnlineQuery
import org.calamares.miga.data.sync.OnlineResult
import org.calamares.miga.data.sync.SyncClient
import org.calamares.miga.data.sync.onlinePhotoPath
import org.calamares.miga.data.sync.toRecipe
import org.calamares.miga.data.local.SettingsRepository
import org.calamares.miga.data.model.Recipe
import org.calamares.miga.data.model.RecipeBookSummary
import org.calamares.miga.data.repository.RecipeRepository

/** State of one question in the conversation. */
sealed interface IdeasEntryState {
    data object Loading : IdeasEntryState
    data class Answered(val answer: IdeasAnswer) : IdeasEntryState
    data class Failed(val reason: String) : IdeasEntryState
}

/** A question (typed or built from the options) and its answer. [label] is what the conversation shows. */
data class IdeasEntry(val id: Int, val label: String, val question: String, val filters: IdeasFilters?, val state: IdeasEntryState)

/**
 * AI recommendations based on the user's recipes: options that can be combined (meal, style, kind
 * of dish, utensil) and free questions, kept as a conversation so follow-ups have context.
 */
class IdeasViewModel(
    private val repository: RecipeRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _entries = MutableStateFlow<List<IdeasEntry>>(emptyList())
    val entries: StateFlow<List<IdeasEntry>> = _entries

    /** The user's recipes by id, to show the ones the AI recommends. */
    private val _recipes = MutableStateFlow<Map<Long, Recipe>>(emptyMap())
    val recipes: StateFlow<Map<Long, Recipe>> = _recipes

    /** The recipes of online books offered to the AI in this conversation, by the id they have in it. */
    private val _onlineRecipes = MutableStateFlow<Map<Long, OnlineIdeaRecipe>>(emptyMap())
    val onlineRecipes: StateFlow<Map<Long, OnlineIdeaRecipe>> = _onlineRecipes

    /** Books a new recipe can be created in (packs are read-only). */
    val targetBooks: StateFlow<List<RecipeBookSummary>> = repository.books.observeRecipeBooks()
        .map { books -> books.filter { it.acceptsRecipes } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var nextId = 0

    /** The number each online recipe has in the conversation, by uid: the same in every answer. */
    private val onlineIds = mutableMapOf<String, Long>()

    /** What the running request is doing (only one runs at a time). */
    private val _progress = MutableStateFlow<AiProgress?>(null)
    val progress: StateFlow<AiProgress?> = _progress

    private val _filters = MutableStateFlow(IdeasFilters())

    /** Options chosen in the "What do you fancy?" panel. */
    val filters: StateFlow<IdeasFilters> = _filters

    /** Utensils typed by the user (e.g. "Thermomix TM31"), offered next to the saved ones. */
    private val customUtensils = MutableStateFlow<List<String>>(emptyList())

    /** Saved utensils plus the ones typed in this screen, without duplicates. */
    val utensilOptions: StateFlow<List<String>> = combine(repository.observeUtensils(), customUtensils) { saved, custom ->
        (saved.map { it.name } + custom).distinctBy { it.trim().lowercase() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setMeal(meal: IdeasMeal) = _filters.update { it.copy(meal = if (it.meal == meal) null else meal) }

    fun toggleStyle(style: IdeasStyle) = _filters.update { it.copy(styles = it.styles.toggled(style)) }

    fun toggleDish(dish: IdeasDish) = _filters.update { it.copy(dishes = it.dishes.toggled(dish)) }

    fun toggleUtensil(name: String) = _filters.update { filters ->
        val selected = filters.utensils.any { it.equals(name, ignoreCase = true) }
        filters.copy(utensils = if (selected) filters.utensils.filterNot { it.equals(name, ignoreCase = true) } else filters.utensils + name)
    }

    /** Adds a utensil typed by the user and selects it. */
    fun addCustomUtensil(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        customUtensils.update { list -> if (list.any { it.equals(trimmed, ignoreCase = true) }) list else list + trimmed }
        if (_filters.value.utensils.none { it.equals(trimmed, ignoreCase = true) }) toggleUtensil(trimmed)
    }

    fun clearFilters() {
        _filters.value = IdeasFilters()
    }

    /**
     * Sends what the bar at the bottom holds: the typed [question], the chosen options, or both. The
     * options are cleared once sent, like an attachment, so a follow-up does not repeat them.
     */
    fun send(question: String) {
        val trimmed = question.trim().take(MAX_IDEAS_QUESTION_CHARS)
        val filters = _filters.value
        if (trimmed.isEmpty() && filters.isEmpty) return
        if (_entries.value.any { it.state == IdeasEntryState.Loading }) return
        val label = listOf(filtersLabel(filters), trimmed).filter { it.isNotBlank() }.joinToString(" · ")
        ask(label, trimmed, filters.takeIf { !it.isEmpty })
        _filters.value = IdeasFilters()
    }

    /** One of the ready-made ideas of the start screen, asked at once. */
    fun askPreset(filters: IdeasFilters) {
        ask(filtersLabel(filters), "", filters)
    }

    fun retry(entryId: Int) {
        val entry = _entries.value.firstOrNull { it.id == entryId } ?: return
        run(entry.copy(state = IdeasEntryState.Loading))
    }

    fun clear() {
        _entries.value = emptyList()
    }

    /** Adds the ingredients of every recipe in [answer] to the shopping list; [onDone] gets a message. */
    fun addToShoppingList(answer: IdeasAnswer, onDone: (String) -> Unit) {
        viewModelScope.launch {
            val online = answer.recipeIds.mapNotNull { _onlineRecipes.value[it] }
            val fetched = online.mapNotNull { wholeRecipe(it) }
            val recipes = answer.recipeIds.mapNotNull { _recipes.value[it] } + fetched
            repository.shopping.addIngredientsToShoppingList(recipes.flatMap { recipe -> recipe.ingredientGroups.flatMap { it.ingredients } })
            // The ones the server did not give are not in the list: say so.
            onDone(
                listOfNotNull(
                    L10n.plural(R.plurals.ideas_added_to_shopping_n, recipes.size).takeIf { recipes.isNotEmpty() },
                    L10n.str(R.string.couldnt_connect_server).takeIf { fetched.size < online.size }
                ).joinToString(". ")
            )
        }
    }

    /** An online recipe with its ingredients: the one kept on this phone or the server's. */
    private suspend fun wholeRecipe(idea: OnlineIdeaRecipe): Recipe? {
        val dto = repository.online.cached(idea.summary.uid)?.dto ?: run {
            val connection = repository.sync.observeSyncConnections().first().firstOrNull { it.id == idea.connectionId } ?: return null
            (SyncClient.fetchOnlineRecipe(connection, idea.summary.uid) as? OnlineResult.Success)?.value
        }
        return dto?.toRecipe(idea.bookId, "", emptyList())
    }

    /**
     * The online recipes to offer for [entry], up to [limit]: the ones already recommended in the
     * conversation, favourites and what the servers find for the request; without a connection,
     * the ones kept on this phone.
     */
    private suspend fun onlineRecipesFor(entry: IdeasEntry, history: List<IdeasTurn>, limit: Int): List<OnlineIdeaRecipe> {
        val sources = repository.sync.observeSyncConnections().first()
            .map { it to repository.online.onlineBooks(it.id) }.filter { (_, books) -> books.isNotEmpty() }
        if (sources.isEmpty()) return emptyList()
        // A follow-up ("and something lighter?") is still about the previous question.
        val question = if (entry.filters == null && questionWords(entry.question).isEmpty()) history.lastOrNull()?.question.orEmpty() else entry.question
        val marked = repository.online.observeMarkedRecipes().first()
        val favorites = marked.filter { it.isFavorite }.map { it.summary.uid }.toSet()

        return sources.flatMap { (connection, books) ->
            val share = limit / sources.size
            val mentioned = history.flatMap { it.answer.recipeIds }.mapNotNull { _onlineRecipes.value[it] }
                .filter { it.connectionId == connection.id }.map { OnlineIdeaMatch(it.summary, it.matches) }
            val liked = marked.filter { it.connectionId == connection.id && it.isFavorite }.map { it.summary }.shuffled()
                .take(share / 3).map { OnlineIdeaMatch(it, emptySet()) }
            val facets = (SyncClient.fetchOnlineFacets(connection, null, OnlineQuery(books = books.keys)) as? OnlineResult.Success)?.value
            val found = facets?.let {
                findOnlineIdeas(question, entry.filters, facets.categories.mapNotNull { it.value }, share) { query, offset, count ->
                    (SyncClient.fetchOnlineRecipes(connection, null, query.copy(books = books.keys), offset, count) as? OnlineResult.Success)?.value
                }
            } ?: books.keys.flatMap { repository.online.cachedSummaries(it) }.map { OnlineIdeaMatch(it, emptySet()) }
            val matches = found.associate { it.summary.uid to it.matches }
            val headers = SyncClient.photoHeaders(connection)
            (mentioned + liked + found).distinctBy { it.summary.uid }.take(share).mapNotNull { match ->
                val summary = match.summary
                val book = books[summary.bookUid] ?: return@mapNotNull null
                OnlineIdeaRecipe(
                    id = onlineIds.getOrPut(summary.uid) { FIRST_ONLINE_IDEA_ID + onlineIds.size },
                    bookId = book.id,
                    connectionId = connection.id,
                    summary = summary,
                    isFavorite = summary.uid in favorites,
                    matches = match.matches + matches[summary.uid].orEmpty(),
                    photoUrl = summary.coverPhotoUid?.let { connection.serverUrl + onlinePhotoPath(summary.uid, it, OnlinePhotoSize.THUMBNAIL, summary.coverPhotoVersion) },
                    photoHeaders = headers
                )
            }
        }
    }

    private fun ask(label: String, question: String, filters: IdeasFilters?) {
        if (_entries.value.any { it.state == IdeasEntryState.Loading }) return
        run(IdeasEntry(nextId++, label, question, filters, IdeasEntryState.Loading))
    }

    private fun run(entry: IdeasEntry) {
        _entries.update { list -> if (list.any { it.id == entry.id }) list.map { if (it.id == entry.id) entry else it } else list + entry }
        viewModelScope.launch {
            val all = repository.getAllRecipesOnce()
            _recipes.value = all.associateBy { it.id }
            val history = _entries.value
                .takeWhile { it.id != entry.id }
                .mapNotNull { previous -> (previous.state as? IdeasEntryState.Answered)?.let { IdeasTurn(previous.label, it.answer) } }
            val result = AiKeepAlive.hold(entry.label) {
                val reporter = AiProgressReporter { progress ->
                    _progress.value = progress
                    status(progress.detail ?: progress.step)
                }
                val online = onlineRecipesFor(entry, history, onlineIdeasLimit(all.size))
                _onlineRecipes.update { known -> known + online.associateBy { it.id } }
                reporter.step(L10n.plural(R.plurals.ai_step_reviewing_recipes_n, all.size + online.size))
                reporter.doing({ L10n.str(R.string.ai_doing_ideas, it) }) {
                    settingsRepository.runAi<IdeasResult>(
                        errorOf = { (it as? IdeasResult.Error)?.reason },
                        error = { IdeasResult.Error(it) },
                        progress = reporter
                    ) { ai -> ai.askIdeas(all, entry.question, entry.filters, history, online) }
                } ?: IdeasResult.Error(L10n.str(R.string.ai_no_provider))
            }
            _progress.value = null
            val state = when (result) {
                is IdeasResult.Success -> IdeasEntryState.Answered(result.answer)
                is IdeasResult.Error -> IdeasEntryState.Failed(result.reason)
            }
            _entries.update { list -> list.map { if (it.id == entry.id) it.copy(state = state) else it } }
            if (state is IdeasEntryState.Answered) {
                AiKeepAlive.announceIfInBackground(L10n.str(R.string.ideas_ready_x, state.answer.title.ifBlank { entry.label }))
            }
        }
    }
}

private fun <T> Set<T>.toggled(item: T): Set<T> = if (item in this) this - item else this + item

/** Short summary of the chosen options, e.g. "Dinner · Healthy · Airfryer". */
fun filtersLabel(filters: IdeasFilters): String =
    (listOfNotNull(filters.meal?.let { mealLabel(it) }) + filters.styles.map { styleLabel(it) } +
        filters.dishes.map { dishLabel(it) } + filters.utensils).joinToString(" · ")

fun mealLabel(meal: IdeasMeal): String = L10n.str(
    when (meal) {
        IdeasMeal.WEEKLY_MENU -> R.string.ideas_weekly_menu
        IdeasMeal.BREAKFAST -> R.string.ideas_meal_breakfast
        IdeasMeal.LUNCH -> R.string.ideas_meal_lunch
        IdeasMeal.SNACK -> R.string.ideas_meal_snack
        IdeasMeal.DINNER -> R.string.ideas_meal_dinner
        IdeasMeal.STARTER -> R.string.ideas_meal_starter
        IdeasMeal.DESSERT -> R.string.ideas_meal_dessert
    }
)

fun mealEmoji(meal: IdeasMeal): String = when (meal) {
    IdeasMeal.WEEKLY_MENU -> "📅"
    IdeasMeal.BREAKFAST -> "🥐"
    IdeasMeal.LUNCH -> "🍲"
    IdeasMeal.SNACK -> "🍪"
    IdeasMeal.DINNER -> "🌙"
    IdeasMeal.STARTER -> "🫒"
    IdeasMeal.DESSERT -> "🍰"
}

fun styleLabel(style: IdeasStyle): String = L10n.str(
    when (style) {
        IdeasStyle.HEALTHY -> R.string.ideas_style_healthy
        IdeasStyle.LIGHT -> R.string.ideas_style_light
        IdeasStyle.QUICK -> R.string.ideas_style_quick
        IdeasStyle.BUDGET -> R.string.ideas_style_budget
        IdeasStyle.VEGETARIAN -> R.string.ideas_style_vegetarian
        IdeasStyle.VEGAN -> R.string.ideas_style_vegan
        IdeasStyle.GLUTEN_FREE -> R.string.ideas_style_gluten_free
        IdeasStyle.KIDS -> R.string.ideas_style_kids
        IdeasStyle.SEASONAL -> R.string.ideas_seasonal
    }
)

fun dishLabel(dish: IdeasDish): String = L10n.str(
    when (dish) {
        IdeasDish.RICE -> R.string.ideas_dish_rice
        IdeasDish.PASTA -> R.string.ideas_dish_pasta
        IdeasDish.LEGUMES -> R.string.ideas_dish_legumes
        IdeasDish.VEGETABLES -> R.string.ideas_dish_vegetables
        IdeasDish.FISH -> R.string.ideas_dish_fish
        IdeasDish.MEAT -> R.string.ideas_dish_meat
        IdeasDish.EGGS -> R.string.ideas_dish_eggs
        IdeasDish.SOUPS -> R.string.ideas_dish_soups
        IdeasDish.SALADS -> R.string.ideas_dish_salads
        IdeasDish.BAKING -> R.string.ideas_dish_baking
    }
)

/** Season emoji for the "in season" option (northern hemisphere). */
fun seasonEmoji(): String = when (localNow().month.number) {
    12, 1, 2 -> "❄️"
    3, 4, 5 -> "🌸"
    6, 7, 8 -> "☀️"
    else -> "🍂"
}
