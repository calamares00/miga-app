package org.calamares.miga.data.export

import kotlinx.serialization.Serializable
import org.calamares.miga.data.model.BookDetails
import org.calamares.miga.data.model.RecipeFaq
import org.calamares.miga.data.model.RecipeTip
import org.calamares.miga.data.model.TemplateItem

/**
 * Schema version of every exported JSON. Files without a "version" key (exported before it existed)
 * are treated as version 0; RecipeExporter migrates old files up to the current version.
 *
 * v1 -> v2: "uid" (recipe and book) and "photos"/"books" so the ZIP can carry the photos. v2 -> v3:
 * optional "health" (AI health rating). v3 -> v4: optional "nutrition" (AI nutrition estimate). v4
 * -> v5: optional "rating" (personal 1-5 stars). Optional fields default to null, so older files
 * need no migration step for them.
 */
const val CURRENT_RECIPE_SCHEMA_VERSION = 5
const val CURRENT_LIBRARY_SCHEMA_VERSION = 5

@Serializable
data class LibraryExportDto(
    val version: Int = CURRENT_LIBRARY_SCHEMA_VERSION,
    val exportedAt: Long,
    val books: List<BookExportDto> = emptyList(),
    val recipes: List<RecipeExportDto>,
    /** Shopping list templates (absent in older backups). */
    val shoppingTemplates: List<TemplateBackupDto> = emptyList(),
    /** Supermarkets and their aisle order (absent in older backups). */
    val shoppingStores: List<StoreBackupDto> = emptyList(),
    /** App settings (see SettingsRepository.exportForBackup); absent in older backups or when left out. */
    val settings: SettingsBackupDto? = null
)

/**
 * Settings carried by a full backup, by preference name. Only the names listed in
 * SettingsRepository are written or restored; API keys and per-device state are never included.
 */
@Serializable
data class SettingsBackupDto(
    val strings: Map<String, String> = emptyMap(),
    val booleans: Map<String, Boolean> = emptyMap()
)

@Serializable
data class TemplateBackupDto(val name: String, val items: List<TemplateItem> = emptyList())

@Serializable
data class StoreBackupDto(val name: String, val argb: Long, val aisleOrder: List<String> = emptyList())

/** Book metadata exported together with its recipes when exporting a book or the whole library. */
@Serializable
data class BookExportDto(
    val uid: String,
    val name: String,
    /**
     * File name of the cover inside "books/<uid>/" in the ZIP, or null when the book has no cover.
     */
    val coverPhotoFileName: String? = null,
    /** Set for an installed pack, which is restored as that pack (read-only, updatable from the catalogue). */
    val packId: String? = null,
    val packVersion: Int? = null,
    val packSeries: String? = null,
    /** Who shared the book and when (see RecipeBookEntity.sharedBy); set by "Share book" and kept in backups. */
    val sharedBy: String? = null,
    val sharedAt: Long? = null,
    /** Description, author and the look of a cover without a photo (see RecipeBookEntity.description). */
    val description: String = "",
    val author: String = "",
    val coverColor: String? = null,
    val coverEmoji: String? = null
) {
    val details: BookDetails get() = BookDetails(description, author, coverColor, coverEmoji).cleaned()
}

@Serializable
data class RecipeExportDto(
    val version: Int = CURRENT_RECIPE_SCHEMA_VERSION,
    val uid: String,
    val name: String,
    val recipeBookName: String,
    val categoryName: String?,
    val difficulty: String,
    val prepTimeMinutes: Int?,
    val cookTimeMinutes: Int?,
    val servings: Int,
    val notes: String,
    val source: String,
    val isFavorite: Boolean,
    val ingredientGroups: List<IngredientGroupDto>,
    val stepGroups: List<StepGroupDto>,
    val tags: List<String>,
    val utensils: List<String>,
    /** Recipe photos; the files live in "recipes/<uid>/" inside the ZIP. */
    val photos: List<PhotoExportDto> = emptyList(),
    /** Cached AI health rating; null when the recipe was never analysed. */
    val health: RecipeHealthDto? = null,
    /** Cached AI nutrition estimate; null when the recipe was never analysed. */
    val nutrition: RecipeNutritionDto? = null,
    /** Personal rating from 1 to 5 stars; null when not rated. */
    val rating: Int? = null,
    /** Where the recipe comes from and its country code (see RecipeOrigin); absent in older files. */
    val origin: String? = null,
    val originCountry: String? = null,
    /** Dated personal notes (absent in older files). */
    val journal: List<JournalNoteDto> = emptyList(),
    /** Last change (epoch ms); a shared book only overwrites a recipe that is older here. */
    val updatedAt: Long? = null,
    /** Who shared it ("Your name" of whoever sent the file or link); see RecipeEntity.sharedBy. */
    val sharedBy: String? = null,
    /** The recipe's own tips and frequently asked questions (absent in older files). */
    val tips: List<RecipeTip> = emptyList(),
    val faq: List<RecipeFaq> = emptyList(),
    /** When it was written or imported, last edited and published (see RecipeEntity); absent in older files. */
    val createdAt: Long? = null,
    val editedAt: Long? = null,
    val publishedAt: Long? = null
)

@Serializable
data class JournalNoteDto(val text: String, val createdAt: Long)

@Serializable
data class RecipeHealthDto(
    val colorLevel: String,
    val description: String,
    val fingerprint: String,
    val analyzedAt: Long
)

@Serializable
data class RecipeNutritionDto(
    val caloriesPerServing: Int,
    val proteinGrams: Double,
    val carbsGrams: Double,
    val fatGrams: Double,
    val fingerprint: String,
    val analyzedAt: Long
)

@Serializable
data class PhotoExportDto(
    val fileName: String,
    val isCover: Boolean,
    /** Sync uid of the photo (see [org.calamares.miga.data.model.RecipePhoto.uid]); absent in older files. */
    val uid: String? = null
)

@Serializable
data class IngredientGroupDto(
    val name: String?,
    val ingredients: List<IngredientDto>
)

@Serializable
data class IngredientDto(
    val name: String,
    val quantity: Double?,
    val unit: String?,
    /** Absent in files of older versions: not optional. */
    val optional: Boolean = false
)

@Serializable
data class StepGroupDto(
    val name: String?,
    val instructions: List<String>
)
