package org.calamares.miga.data.stats

import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.TimeZone
import kotlinx.datetime.LocalDate
import kotlin.time.Instant
import org.calamares.miga.data.model.Difficulty
import org.calamares.miga.data.model.MissingField
import org.calamares.miga.data.model.RecipeFilter
import org.calamares.miga.data.model.Recipe
import org.calamares.miga.data.model.RecipeBook
import org.calamares.miga.data.model.RecipeOrigin

/**
 * A recipe in a ranking, with the value it is ranked by (times cooked, stars...). A recipe of an
 * online book has its [online] book and uid instead of a local id.
 */
data class RankedRecipe(val recipeId: Long, val name: String, val value: Int, val online: OnlineRef? = null)

/** Where a recipe of an online book opens: its book and its uid. */
data class OnlineRef(val bookId: Long, val uid: String)

/** An online book for the statistics: its name and how many recipes it has on the server. */
data class OnlineBookCount(val name: String, val recipes: Int)

/** The user's favourite and rating on a recipe of an online book, kept on the phone. */
data class OnlineMarkStat(val ref: OnlineRef, val name: String, val isFavorite: Boolean, val rating: Int?)

/**
 * A label and how many recipes have it; [filter] lists those recipes in the search screen (null
 * for an entry that adds up several, like "Others").
 */
data class CountEntry(val label: String, val count: Int, val filter: RecipeFilter? = null)

/** Everything the statistics screen shows about the recipe library. */
data class LibraryStats(
    /** Every recipe, those of the online books (on the server) included. */
    val totalRecipes: Int,
    /** The recipes on this phone: the rest of the figures describe them. */
    val localRecipes: Int,
    val totalBooks: Int,
    val favorites: Int,
    val timesCookedTotal: Int,
    val photos: Int,
    val addedThisMonth: Int,
    /** Average prep + cook time of the recipes that have one; null when none has. */
    val averageMinutes: Int?,
    val quickRecipes: Int,
    val longestRecipe: RankedRecipe?,
    val averageRating: Double?,
    val ratedRecipes: Int,
    val mostCooked: List<RankedRecipe>,
    val topRated: List<RankedRecipe>,
    val byBook: List<CountEntry>,
    val byCategory: List<CountEntry>,
    val byDifficulty: List<CountEntry>,
    val topIngredients: List<CountEntry>,
    val topTags: List<CountEntry>,
    /** Recipes per country of origin, labelled with the flag and the country name. */
    val byOrigin: List<CountEntry>,
    val withoutPhoto: Int,
    val withoutCategory: Int,
    val withoutIngredients: Int,
    val withoutSteps: Int,
    val withoutTime: Int
) {
    val incomplete: Boolean
        get() = withoutPhoto + withoutCategory + withoutIngredients + withoutSteps + withoutTime > 0
}

object LibraryStatsCalculator {

    const val QUICK_RECIPE_MINUTES = 30
    private const val MAX_RANKED = 5
    private const val MAX_CATEGORIES = 8
    private const val MAX_BOOKS = 8
    private const val MAX_INGREDIENTS = 10
    private const val MAX_TAGS = 12

    /**
     * Computes the statistics in memory. [uncategorized] and [others] are the labels for recipes
     * without a category and for the categories beyond the ones listed. The online books
     * ([onlineBooks], whose recipes stay on the server) count in the totals and per book, and the
     * favourites and ratings on their recipes ([onlineMarks]) in those figures; the rest describes
     * the recipes on this phone.
     */
    fun compute(
        recipes: List<Recipe>,
        books: List<RecipeBook>,
        now: Long,
        uncategorized: String,
        others: String,
        difficultyLabel: (Difficulty) -> String = { it.label },
        onlineBooks: List<OnlineBookCount> = emptyList(),
        onlineMarks: List<OnlineMarkStat> = emptyList()
    ): LibraryStats {
        val timed = recipes.mapNotNull { recipe -> recipe.totalTimeMinutes?.takeIf { it > 0 }?.let { recipe to it } }
        val rated = recipes.filter { it.rating != null }.map { RatedEntry(RankedRecipe(it.id, it.name, it.rating!!), it.timesCooked) } +
            onlineMarks.filter { it.rating != null }.map { RatedEntry(RankedRecipe(0L, it.name, it.rating!!, it.ref), 0) }
        return LibraryStats(
            totalRecipes = recipes.size + onlineBooks.sumOf { it.recipes },
            localRecipes = recipes.size,
            totalBooks = books.size,
            favorites = recipes.count { it.isFavorite } + onlineMarks.count { it.isFavorite },
            timesCookedTotal = recipes.sumOf { it.timesCooked },
            photos = recipes.sumOf { it.photos.size },
            addedThisMonth = recipes.count { sameMonth(it.createdAt, now) },
            averageMinutes = timed.takeIf { it.isNotEmpty() }?.map { it.second }?.average()?.toInt(),
            quickRecipes = timed.count { it.second <= QUICK_RECIPE_MINUTES },
            longestRecipe = timed.maxByOrNull { it.second }?.let { (recipe, minutes) -> RankedRecipe(recipe.id, recipe.name, minutes) },
            averageRating = rated.takeIf { it.isNotEmpty() }?.map { it.recipe.value }?.average(),
            ratedRecipes = rated.size,
            mostCooked = recipes.filter { it.timesCooked > 0 }
                .sortedWith(compareByDescending<Recipe> { it.timesCooked }.thenBy { it.name.lowercase() })
                .take(MAX_RANKED)
                .map { RankedRecipe(it.id, it.name, it.timesCooked) },
            topRated = rated
                .sortedWith(compareByDescending<RatedEntry> { it.recipe.value }.thenByDescending { it.timesCooked }.thenBy { it.recipe.name.lowercase() })
                .take(MAX_RANKED)
                .map { it.recipe },
            // An online book's recipes are not on the phone: no search to open.
            byBook = (recipes.groupingBy { it.recipeBookName }.eachCount()
                .map { (name, count) -> CountEntry(name, count, RecipeFilter(bookNames = setOf(name))) } +
                onlineBooks.filter { it.recipes > 0 }.map { CountEntry(it.name, it.recipes) })
                .sortedByDescending { it.count }
                .take(MAX_BOOKS),
            byCategory = topWithOthers(
                recipes.groupingBy { it.categoryName?.takeIf { name -> name.isNotBlank() } ?: uncategorized }.eachCount(),
                MAX_CATEGORIES,
                others
            ).map { entry ->
                when (entry.label) {
                    others -> entry
                    uncategorized -> entry.copy(filter = RecipeFilter(missing = setOf(MissingField.CATEGORY)))
                    else -> entry.copy(filter = RecipeFilter(categoryNames = setOf(entry.label)))
                }
            },
            byDifficulty = Difficulty.entries
                .map { difficulty ->
                    CountEntry(difficultyLabel(difficulty), recipes.count { it.difficulty == difficulty }, RecipeFilter(difficulties = setOf(difficulty)))
                }
                .filter { it.count > 0 },
            topIngredients = mostCommon(recipes.map { recipe -> recipe.ingredientGroups.flatMap { group -> group.ingredients.map { it.name } } }, MAX_INGREDIENTS)
                .map { it.copy(filter = RecipeFilter(ingredients = setOf(it.label))) },
            topTags = mostCommon(recipes.map { it.tags }, MAX_TAGS)
                .map { it.copy(filter = RecipeFilter(tags = setOf(it.label))) },
            byOrigin = recipes.mapNotNull { it.originCountry }.groupingBy { it }.eachCount()
                .map { (code, count) -> CountEntry(RecipeOrigin.label(null, code).orEmpty(), count, RecipeFilter(origins = setOf(code))) }
                .sortedByDescending { it.count }
                .take(MAX_CATEGORIES),
            withoutPhoto = recipes.count { MissingField.PHOTO.isMissingIn(it) },
            withoutCategory = recipes.count { MissingField.CATEGORY.isMissingIn(it) },
            withoutIngredients = recipes.count { MissingField.INGREDIENTS.isMissingIn(it) },
            withoutSteps = recipes.count { MissingField.STEPS.isMissingIn(it) },
            withoutTime = recipes.count { MissingField.TIME.isMissingIn(it) }
        )
    }

    private data class RatedEntry(val recipe: RankedRecipe, val timesCooked: Int)

    /** The [max] largest counts, plus one entry with the rest added up under [others]. */
    private fun topWithOthers(counts: Map<String, Int>, max: Int, others: String): List<CountEntry> {
        val sorted = counts.map { (label, count) -> CountEntry(label, count) }.sortedByDescending { it.count }
        if (sorted.size <= max) return sorted
        return sorted.take(max - 1) + CountEntry(others, sorted.drop(max - 1).sumOf { it.count })
    }

    /**
     * The names that appear in most recipes ([namesPerRecipe] has one list per recipe), compared
     * without case or extra spaces. Each is shown as first written.
     */
    private fun mostCommon(namesPerRecipe: List<List<String>>, max: Int): List<CountEntry> {
        val counts = LinkedHashMap<String, Int>()
        val labels = HashMap<String, String>()
        namesPerRecipe.forEach { names ->
            names.mapNotNull { name ->
                val label = name.trim().replace(Regex("\\s+"), " ")
                label.takeIf { it.isNotEmpty() }?.let { it.lowercase() to it }
            }.distinctBy { it.first }.forEach { (key, label) ->
                counts[key] = (counts[key] ?: 0) + 1
                labels.getOrPut(key) { label.replaceFirstChar { it.uppercase() } }
            }
        }
        return counts.entries
            .filter { it.value > 1 || counts.size <= max }
            .sortedByDescending { it.value }
            .take(max)
            .map { CountEntry(labels.getValue(it.key), it.value) }
    }

    /** First moment of the month of [now], to list the recipes added this month. */
    fun startOfMonth(now: Long): Long {
        val zone = TimeZoneContext.System.currentTimeZone()
        val today = dateOf(now, zone)
        return LocalDate(today.year, today.month, 1).atStartOfDayIn(zone).toEpochMilliseconds()
    }

    private fun sameMonth(epochMillis: Long, now: Long): Boolean {
        val zone = TimeZoneContext.System.currentTimeZone()
        val entry = dateOf(epochMillis, zone)
        val current = dateOf(now, zone)
        return entry.year == current.year && entry.month == current.month
    }

    private fun dateOf(epochMillis: Long, zone: TimeZone): LocalDate = Instant.fromEpochMilliseconds(epochMillis).toLocalDateTime(zone).date
}
