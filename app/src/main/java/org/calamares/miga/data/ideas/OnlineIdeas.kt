package org.calamares.miga.data.ideas

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.calamares.miga.data.allergens.Allergen
import org.calamares.miga.data.model.BuiltInCategory
import org.calamares.miga.data.model.RecipeCategories
import org.calamares.miga.data.model.RecipeOrigin
import org.calamares.miga.data.sync.OnlineQuery
import org.calamares.miga.data.sync.OnlineRecipePageDto
import org.calamares.miga.data.sync.OnlineRecipeSummaryDto
import java.text.Normalizer
import java.util.Locale
import kotlin.random.Random

/** Online recipes described to the AI at least (when there are that many), however many are on the phone. */
private const val MIN_ONLINE_RECIPES = 150
private const val PAGE = 40
private const val MAX_QUESTION_WORDS = 6

/**
 * First id given to online recipes in the conversation. They have no local row, and the answers
 * refer to recipes by a positive number, so they are numbered from here, far above any local id.
 */
const val FIRST_ONLINE_IDEA_ID = 1_000_000L

/**
 * A recipe of an online book offered to the AI, numbered [id] in this conversation (see
 * [FIRST_ONLINE_IDEA_ID]). [matches] are the words of the request the server found in it: its
 * summary has no ingredients, so this is how the model knows it has them.
 */
data class OnlineIdeaRecipe(
    val id: Long,
    val bookId: Long,
    val connectionId: Long,
    val summary: OnlineRecipeSummaryDto,
    val isFavorite: Boolean = false,
    val matches: Set<String> = emptySet(),
    val photoUrl: String? = null,
    val photoHeaders: Map<String, String> = emptyMap()
)

/** A recipe found on the server for a request, before it is numbered. */
data class OnlineIdeaMatch(val summary: OnlineRecipeSummaryDto, val matches: Set<String>)

/** One search on the server; [words] are what it looks for, to tell the model. */
internal data class OnlineIdeasSearch(val query: OnlineQuery, val words: Set<String> = emptySet())

/** How many online recipes go with [localCount] recipes of the phone. */
fun onlineIdeasLimit(localCount: Int): Int = maxOf(MIN_ONLINE_RECIPES, MAX_CATALOG_RECIPES - localCount)

/**
 * The searches that find recipes for a request in books too large to send whole: the words of the
 * [question], the chosen utensils, the categories of the chosen meal and dishes, and at the end
 * any recipe that meets the conditions, for variety. [bookCategories] are the categories the books
 * use, which may not be the app's ("Carnes y Embutidos").
 */
internal fun onlineIdeasSearches(question: String, filters: IdeasFilters?, bookCategories: List<String>): List<OnlineIdeasSearch> {
    val base = baseQuery(filters?.styles.orEmpty())
    val words = questionWords(question)
    val searches = mutableListOf<OnlineIdeasSearch>()
    if (words.size > 1) searches += OnlineIdeasSearch(base.copy(text = words.joinToString(" ")), words.toSet())
    words.forEach { searches += OnlineIdeasSearch(base.copy(text = it), setOf(it)) }
    filters?.utensils.orEmpty().flatMap(::utensilSearches).distinct().forEach { searches += OnlineIdeasSearch(base.copy(text = it), setOf(it)) }
    filters?.let(::categoriesFor).orEmpty().forEach { category ->
        val names = bookCategories.filter { category.isIn(it) }.toSet()
        if (names.isNotEmpty()) searches += OnlineIdeasSearch(base.copy(categories = names))
    }
    searches += OnlineIdeasSearch(base)
    return searches
}

/**
 * Up to [limit] recipes for the request, taking turns between its searches. [fetch] asks the
 * server for a page and gives null when it cannot; null is returned when the first one fails, so
 * the caller can use what the phone keeps.
 */
suspend fun findOnlineIdeas(
    question: String,
    filters: IdeasFilters?,
    bookCategories: List<String>,
    limit: Int,
    random: Random = Random.Default,
    fetch: suspend (query: OnlineQuery, offset: Int, limit: Int) -> OnlineRecipePageDto?
): List<OnlineIdeaMatch>? {
    val searches = onlineIdeasSearches(question, filters, bookCategories)
    // The first page alone: without a connection the rest would only wait for nothing.
    val general = searches.last()
    val first = fetch(general.query, 0, PAGE) ?: return null
    val pages = (limit / (PAGE * searches.size)).coerceIn(1, 8)
    val found = coroutineScope {
        searches.map { search ->
            async {
                val start = if (search === general) first else fetch(search.query, 0, PAGE)
                // The server sorts by name: pages spread over the whole list, not only the "A"s.
                val more = start?.let { spreadOffsets(it.total, pages, random) }.orEmpty()
                    .mapNotNull { fetch(search.query, it, PAGE) }
                (listOfNotNull(start) + more).flatMap { it.recipes }.distinctBy { it.uid }.shuffled(random)
            }
        }.awaitAll()
    }
    val matches = LinkedHashMap<String, OnlineIdeaMatch>()
    val turns = found.maxOf { it.size }
    for (turn in 0 until turns) {
        for (index in found.indices) {
            val summary = found[index].getOrNull(turn) ?: continue
            if (summary.uid !in matches && matches.size < limit) matches[summary.uid] = OnlineIdeaMatch(summary, emptySet())
        }
    }
    searches.forEachIndexed { index, search ->
        if (search.words.isNotEmpty()) found[index].forEach { row -> matches.computeIfPresent(row.uid) { _, match -> match.copy(matches = match.matches + search.words) } }
    }
    return matches.values.toList()
}

/** Where to read [count] more pages of a list of [total] after the first one: one in each equal part of the rest. */
internal fun spreadOffsets(total: Int, count: Int, random: Random): List<Int> {
    val rest = total - PAGE
    if (rest <= 0) return emptyList()
    if (rest <= PAGE * count) return (PAGE until total step PAGE).toList()
    val part = rest / count
    return (0 until count).map { PAGE + it * part + random.nextInt(part - PAGE + 1) }
}

/** One compact line, as [describeRecipe]; without ingredients, which a summary does not have. */
internal fun describeOnlineRecipe(recipe: OnlineIdeaRecipe): String = buildString {
    val summary = recipe.summary
    append(recipe.id).append(" | ").append(summary.name).append(" | online")
    summary.categoryName?.takeIf { it.isNotBlank() }?.let { append(" | category: ").append(it) }
    val origin = summary.origin?.takeIf { it.isNotBlank() } ?: RecipeOrigin.normalizeCountry(summary.originCountry)?.let { RecipeOrigin.countryName(it, Locale.ENGLISH) }
    origin?.let { append(" | origin: ").append(it) }
    if (summary.tags.isNotEmpty()) append(" | tags: ").append(summary.tags.joinToString(", "))
    summary.totalTimeMinutes?.let { append(" | ").append(it).append(" min") }
    if (recipe.isFavorite) append(" | favourite")
    if (recipe.matches.isNotEmpty()) append(" | has: ").append(recipe.matches.joinToString(", "))
    if (summary.allergens.isNotEmpty()) append(" | allergens: ").append(summary.allergens.joinToString(", ") { it.lowercase(Locale.ROOT).replace('_', ' ') })
}

/** The styles the server can check. */
private fun baseQuery(styles: Set<IdeasStyle>): OnlineQuery {
    val without = buildSet {
        if (IdeasStyle.GLUTEN_FREE in styles) add(Allergen.GLUTEN)
        if (IdeasStyle.VEGETARIAN in styles || IdeasStyle.VEGAN in styles) addAll(listOf(Allergen.FISH, Allergen.CRUSTACEANS, Allergen.MOLLUSCS))
        if (IdeasStyle.VEGAN in styles) addAll(listOf(Allergen.EGGS, Allergen.MILK))
    }
    return OnlineQuery(
        maxMinutes = if (IdeasStyle.QUICK in styles) 30 else null,
        health = if (IdeasStyle.HEALTHY in styles) setOf("GREEN") else emptySet(),
        without = without.map { it.name }.toSet(),
        // "May contain" depends on the product bought; the model is told about what always has it.
        mayContain = true
    )
}

/** The app's categories for the chosen kinds of dish or, without any, for the meal. */
private fun categoriesFor(filters: IdeasFilters): List<BuiltInCategory> {
    val categories = with(RecipeCategories) {
        if (filters.dishes.isNotEmpty()) {
            filters.dishes.flatMap { dish ->
                when (dish) {
                    IdeasDish.RICE -> listOf(RICE)
                    IdeasDish.PASTA -> listOf(PASTA)
                    IdeasDish.LEGUMES -> listOf(LEGUMES)
                    IdeasDish.VEGETABLES -> listOf(VEGETABLES)
                    IdeasDish.FISH -> listOf(FISH)
                    IdeasDish.MEAT -> listOf(MEAT)
                    IdeasDish.EGGS -> listOf(EGGS)
                    IdeasDish.SOUPS -> listOf(SOUPS, STEWS)
                    IdeasDish.SALADS -> listOf(SALADS)
                    IdeasDish.BAKING -> listOf(BAKING, BREADS)
                }
            }
        } else {
            when (filters.meal) {
                IdeasMeal.WEEKLY_MENU -> listOf(LEGUMES, FISH, MEAT, VEGETABLES, RICE, PASTA, EGGS, SOUPS, SALADS, STEWS)
                IdeasMeal.LUNCH -> listOf(LEGUMES, FISH, MEAT, VEGETABLES, RICE, PASTA, STEWS)
                IdeasMeal.DINNER -> listOf(FISH, EGGS, SOUPS, SALADS, VEGETABLES, MEAT)
                IdeasMeal.BREAKFAST, IdeasMeal.SNACK -> listOf(BREAKFAST, SMOOTHIES, BAKING)
                IdeasMeal.STARTER -> listOf(APPETIZERS, STARTERS, SALADS)
                IdeasMeal.DESSERT -> listOf(DESSERTS, BAKING, ICE_CREAM)
                null -> emptyList()
            }
        }
    }
    val meatless = IdeasStyle.VEGETARIAN in filters.styles || IdeasStyle.VEGAN in filters.styles
    return if (meatless) categories - setOf(RecipeCategories.MEAT, RecipeCategories.FISH) else categories
}

/** Whether the books' category [name] is this one or includes it: they share a word ("Arroces y Pastas"). */
private fun BuiltInCategory.isIn(name: String): Boolean {
    val own = wordsOf("$es $en").filter { it.length >= 4 }
    return wordsOf(name).any { it in own }
}

/** What to search for a utensil: its name without the model ("Thermomix TM31"), or how recipes call an air fryer. */
private fun utensilSearches(name: String): List<String> {
    val words = wordsOf(name)
    if (words.joinToString("").contains("airfryer") || words.containsAll(listOf("freidora", "aire"))) return listOf("airfryer", "freidora aire")
    return listOfNotNull(words.firstOrNull { it.length >= 3 && it.none(Char::isDigit) })
}

/** The words of a question worth looking for (ingredients, dishes...), in a form that finds singular and plural. */
internal fun questionWords(question: String): List<String> =
    wordsOf(question.take(MAX_IDEAS_QUESTION_CHARS))
        .filter { it.length >= 3 && it !in COMMON_WORDS && it.none(Char::isDigit) }
        .map(::stem).distinct().take(MAX_QUESTION_WORDS)

/** The server looks for the text anywhere in a word: "lentejas" is searched as "lenteja", "limones" as "limon". */
private fun stem(word: String): String = when {
    word.length > 5 && word.endsWith("es") && word[word.length - 3] in "lnrdj" -> word.dropLast(2)
    word.length > 4 && word.endsWith("s") && !word.endsWith("ss") -> word.dropLast(1)
    else -> word
}

private fun wordsOf(text: String): List<String> =
    Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        .split(Regex("[^\\p{L}\\d]+")).filter { it.isNotEmpty() }

/** Words of a request that say nothing about the recipe, in Spanish and English, without accents. */
private val COMMON_WORDS = """
    que con sin para por los las una uno unos unas del este esta esto estos estas ese esa eso como cual cuales cuando
    donde hay hago hacer haria puedo puedes podria quiero quisiera necesito tengo tenemos tiene dame dime algo alguna alguno
    algun algunas algunos mas menos muy mucho mucha poco poca otra otro otras otros son ser sea estar mis tus sus nos
    receta recetas plato platos idea ideas comida comidas comer cocinar cocina cocino preparar cena cenar cenas almuerzo
    desayuno desayunar merienda merendar menu semana semanal dia dias hoy manana noche tarde casa familia persona personas
    ninos gente amigos invitados rico rica ricos ricas bueno buena buenos buenas facil faciles rapido rapida rapidos rapidas
    sano sana sanos sanas saludable saludables ligero ligera ligeros ligeras barato barata economico nuevo nueva favor
    gracias usar aprovechar sobra sobras sobrado nevera frigorifico ingredientes ingrediente tipo tiempo minutos horas mejor
    puede pueden debo sirve sirven recomienda recomiendas recomiendame sugiere sugiereme gustaria apetece
    the and with without for from what which how when where can could should would make made cook cooking some any have has
    had this that these those are you your our want need give tell something recipe recipes dish dishes food meal meals
    dinner lunch breakfast snack week weekly day days today tomorrow tonight easy quick fast healthy light cheap good best
    nice new more less very lot please thanks use using leftover leftovers fridge ingredient ingredients minutes hours time
    people kids family friends guests like about into not
""".trim().split(Regex("\\s+")).toSet()
