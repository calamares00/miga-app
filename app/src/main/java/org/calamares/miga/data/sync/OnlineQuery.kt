package org.calamares.miga.data.sync

import java.net.URLEncoder
import org.calamares.miga.data.model.SortOption

/** Page size of the online lists (the server allows up to [ONLINE_MAX_PAGE_SIZE]). */
const val ONLINE_PAGE_SIZE = 50
const val ONLINE_MAX_PAGE_SIZE = 200

/**
 * The order of an online list (miga-server 1.14.0; an older one ignores it): by name, or by a date
 * with the newest first and the recipes without it at the end.
 */
enum class OnlineSort { NAME, CREATED, PUBLISHED, EDITED }

/** [rows] in this order, for the lists made on the phone (favourites, or without a connection). */
fun OnlineSort.sorted(rows: List<OnlineRecipeSummaryDto>): List<OnlineRecipeSummaryDto> {
    val byName = rows.sortedBy { it.name.lowercase() }
    return when (this) {
        OnlineSort.NAME -> byName
        OnlineSort.CREATED -> byName.sortedByDescending { it.createdAt ?: Long.MIN_VALUE }
        OnlineSort.PUBLISHED -> byName.sortedByDescending { it.publishedAt ?: Long.MIN_VALUE }
        OnlineSort.EDITED -> byName.sortedByDescending { it.editedAt ?: Long.MIN_VALUE }
    }
}

/** [rows] grouped by category, those without one last, keeping their order inside each. */
fun groupedByCategory(rows: List<OnlineRecipeSummaryDto>): List<OnlineRecipeSummaryDto> =
    rows.sortedWith(compareBy<OnlineRecipeSummaryDto, String?>(nullsLast()) { it.categoryName?.lowercase() }.thenBy { it.categoryName })

/**
 * The filters of an online search (miga-server 1.10.0, /sync/online): all optional, all must hold.
 * [categories] may hold "" for "without a category". Values are server codes: difficulties EASY,
 * MEDIUM, HARD; [health] GREEN, YELLOW, RED; [without] allergen codes (see Allergen); [countries]
 * ISO 3166-1 alpha-2.
 */
data class OnlineQuery(
    val text: String = "",
    val categories: Set<String> = emptySet(),
    val difficulties: Set<String> = emptySet(),
    val maxMinutes: Int? = null,
    val health: Set<String> = emptySet(),
    val without: Set<String> = emptySet(),
    val mayContain: Boolean = false,
    val tags: Set<String> = emptySet(),
    val countries: Set<String> = emptySet(),
    /** Only in the searches across books: their uids. */
    val books: Set<String> = emptySet(),
    val sort: OnlineSort = OnlineSort.NAME,
    /** Grouped by category, in [sort] order inside each. */
    val byCategory: Boolean = false
) {
    /** Any filter besides the text. */
    val hasFilters: Boolean
        get() = categories.isNotEmpty() || difficulties.isNotEmpty() || maxMinutes != null || health.isNotEmpty() ||
            without.isNotEmpty() || tags.isNotEmpty() || countries.isNotEmpty()

    /**
     * The query string (without "?") for these filters, plus paging when [offset] or [limit] are
     * given. Repeated parameters keep a stable (sorted) order, so equal queries give equal URLs.
     */
    fun toQueryString(offset: Int? = null, limit: Int? = null): String {
        val params = mutableListOf<Pair<String, String>>()
        text.trim().takeIf { it.isNotEmpty() }?.let { params += "q" to it }
        categories.sorted().forEach { params += "category" to it }
        difficulties.sorted().forEach { params += "difficulty" to it }
        maxMinutes?.let { params += "maxMinutes" to it.toString() }
        health.sorted().forEach { params += "health" to it }
        without.sorted().forEach { params += "without" to it }
        if (without.isNotEmpty() && mayContain) params += "mayContain" to "true"
        tags.sorted().forEach { params += "tag" to it }
        countries.sorted().forEach { params += "country" to it }
        books.sorted().forEach { params += "book" to it }
        if (sort != OnlineSort.NAME) params += "sort" to sort.name.lowercase()
        if (byCategory) params += "group" to "category"
        offset?.let { params += "offset" to it.coerceAtLeast(0).toString() }
        limit?.let { params += "limit" to it.coerceIn(1, ONLINE_MAX_PAGE_SIZE).toString() }
        return params.joinToString("&") { (key, value) -> "$key=${encode(value)}" }
    }

    companion object {
        /** Percent-encoding for a query value; spaces as %20 rather than "+". */
        fun encode(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    }
}

/** Where the next page of an online list starts, or null when [page] was the last one. */
fun OnlineRecipePageDto.nextOffset(): Int? {
    val next = offset + recipes.size
    return next.takeIf { recipes.isNotEmpty() && it < total }
}

/** Widths the server resizes photos to (`w=`). */
enum class OnlinePhotoSize(val width: Int) { THUMBNAIL(320), MEDIUM(640), FULL(1080) }

/**
 * Path of a photo resized by the server; [version] (the photo's `updatedAt`) makes the URL change
 * when the photo does, so it can be cached for good.
 */
fun onlinePhotoPath(recipeUid: String, photoUid: String, size: OnlinePhotoSize, version: Long?): String =
    "/sync/recipes/${OnlineQuery.encode(recipeUid)}/photos/${OnlineQuery.encode(photoUid)}?w=${size.width}" +
        (version?.let { "&v=$it" } ?: "")

/**
 * The app's search ([RecipeFilter]) as an online search, to look in online books too; null when
 * there is no text to search or it uses a condition the server cannot apply (favourites, utensils,
 * ingredients, the statistics' conditions other than time).
 */
fun org.calamares.miga.data.model.RecipeFilter.toOnlineQuery(): OnlineQuery? {
    if (query.trim().length < 2) return null
    if (onlyFavorites || utensils.isNotEmpty() || ingredients.isNotEmpty()) return null
    if (bookNames.isNotEmpty() || missing.isNotEmpty() || onlyCooked || onlyRated || addedSince != null) return null
    val gluten = org.calamares.miga.data.allergens.Allergen.GLUTEN.name
    // "For coeliacs" leaves out what always has gluten and keeps "may contain"; with other
    // allergens to leave out, the stricter reading is kept.
    val coeliacOnly = coeliacFriendly && withoutAllergens.isEmpty()
    return OnlineQuery(
        text = query.trim(),
        categories = categoryNames,
        difficulties = difficulties.map { it.name }.toSet(),
        maxMinutes = maxMinutes,
        without = withoutAllergens.map { it.name }.toSet() + listOfNotNull(gluten.takeIf { coeliacFriendly }),
        mayContain = allowMayContain || coeliacOnly,
        tags = tags,
        countries = origins,
        sort = when (sortOption) {
            SortOption.RECENT -> OnlineSort.CREATED
            SortOption.PUBLISHED -> OnlineSort.PUBLISHED
            SortOption.EDITED -> OnlineSort.EDITED
            else -> OnlineSort.NAME
        }
    )
}
