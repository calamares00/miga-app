package org.calamares.miga.data.sync

import kotlinx.serialization.Serializable

// --- Online books (miga-server 1.10.0, /sync/online): browsing a book on the server ---

/** A recipe as a row of an online list: enough to show and filter it without its content. */
@Serializable
data class OnlineRecipeSummaryDto(
    val uid: String,
    val bookUid: String,
    val name: String,
    val categoryName: String? = null,
    /** EASY, MEDIUM or HARD. */
    val difficulty: String = "MEDIUM",
    val prepTimeMinutes: Int? = null,
    val cookTimeMinutes: Int? = null,
    val totalTimeMinutes: Int? = null,
    val servings: Int = 0,
    val origin: String? = null,
    val originCountry: String? = null,
    val tags: List<String> = emptyList(),
    /** GREEN, YELLOW or RED; null without a rating. */
    val healthColor: String? = null,
    val caloriesPerServing: Int? = null,
    /** Allergen codes (see Allergen) an ingredient always brings. */
    val allergens: List<String> = emptyList(),
    /** Allergen codes that depend on the product bought ("may contain"). */
    val mayContain: List<String> = emptyList(),
    val coverPhotoUid: String? = null,
    /** `updatedAt` of the cover photo, sent as `v=` so the photo can be cached for good. */
    val coverPhotoVersion: Long? = null,
    val photoCount: Int = 0,
    /** See [RecipeSyncDto.createdAt]. */
    val createdAt: Long? = null,
    val editedAt: Long? = null,
    val publishedAt: Long? = null,
    val updatedAt: Long = 0,
    val revision: Long = 0
)

/** A page of recipes in the order asked for (see [OnlineSort]); the next one starts at [offset] + [limit] while below [total]. */
@Serializable
data class OnlineRecipePageDto(
    val total: Int,
    val offset: Int = 0,
    val limit: Int = 0,
    val indexRevision: Long = 0,
    val recipes: List<OnlineRecipeSummaryDto> = emptyList(),
    /** The rows come grouped by category, as asked (miga-server 1.14.3; older ones ignore it). */
    val groupedByCategory: Boolean = false
)

/** A value of a filter and how many recipes have it; a null [value] counts those without one. */
@Serializable
data class OnlineFacetCountDto(val value: String? = null, val count: Int = 0)

/** What the filter chips of an online book can offer, with how many recipes each matches. */
@Serializable
data class OnlineFacetsDto(
    val total: Int = 0,
    val indexRevision: Long = 0,
    val categories: List<OnlineFacetCountDto> = emptyList(),
    val tags: List<OnlineFacetCountDto> = emptyList(),
    val difficulties: List<OnlineFacetCountDto> = emptyList(),
    val healthColors: List<OnlineFacetCountDto> = emptyList(),
    val originCountries: List<OnlineFacetCountDto> = emptyList(),
    val freeOf: List<OnlineFacetCountDto> = emptyList()
)

/** A whole recipe as /sync/changes sends it, with its live photos in order. */
@Serializable
data class OnlineRecipeDto(val recipe: RecipeSyncDto, val photos: List<PhotoMetaDto> = emptyList())
