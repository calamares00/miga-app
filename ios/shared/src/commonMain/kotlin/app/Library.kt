package org.calamares.miga

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.calamares.miga.compat.System
import org.calamares.miga.data.export.LibraryExportDto
import org.calamares.miga.data.export.RecipeExportDto
import org.calamares.miga.data.export.toDraft
import org.calamares.miga.data.local.AppDatabase
import org.calamares.miga.data.local.dao.RecipeBookWithCount
import org.calamares.miga.data.local.entity.CategoryEntity
import org.calamares.miga.data.local.entity.IngredientEntity
import org.calamares.miga.data.local.entity.RecipeBookEntity
import org.calamares.miga.data.local.entity.RecipeEntity
import org.calamares.miga.data.local.entity.RecipePhotoEntity
import org.calamares.miga.data.local.entity.RecipeUtensilCrossRef
import org.calamares.miga.data.local.entity.StepEntity
import org.calamares.miga.data.local.entity.UtensilEntity
import org.calamares.miga.data.model.Recipe
import org.calamares.miga.data.model.RecipeBookSummary
import org.calamares.miga.data.model.RecipeExtrasJson
import org.calamares.miga.data.repository.toDomain
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask

@Serializable
private class BundledPack(val id: String, val version: Int, val series: String? = null)

/**
 * The app's database on iPhone, filled the first time with the recipe packs in the app bundle.
 * Same tables and queries as Android; a small part of what RecipeRepository does with them.
 */
@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
class Library {
    private val documents = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true).first().toString()
    private val db = Room.databaseBuilder<AppDatabase>("$documents/${AppDatabase.DATABASE_NAME}")
        // Not the phone's SQLite: Apple builds it without extensions and androidx.sqlite can't open it.
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .build()
    private val json = Json { ignoreUnknownKeys = true }

    fun books(): Flow<List<RecipeBookSummary>> = db.recipeBookDao().observeAllWithCounts().map { books -> books.map { it.toSummary() } }

    fun recipes(bookId: Long): Flow<List<Recipe>> = db.recipeDao().observeAllWithDetailsForBook(bookId).map { list -> list.map { it.toDomain().withPhotoPaths() } }

    fun recipe(id: Long): Flow<Recipe?> = db.recipeDao().observeWithDetails(id).map { it?.toDomain()?.withPhotoPaths() }

    suspend fun setFavorite(id: Long, favorite: Boolean) = db.recipeDao().setFavorite(id, favorite)

    suspend fun setRating(id: Long, rating: Int) = db.recipeDao().setRating(id, rating)

    suspend fun installBundledPacks() {
        val folders = NSFileManager.defaultManager.contentsOfDirectoryAtPath("$bundleFolder/packs", null).orEmpty().map { it.toString() }
        folders.sorted().forEach { folder ->
            val pack = json.decodeFromString(BundledPack.serializer(), readText("$bundleFolder/packs/$folder/pack.json") ?: return@forEach)
            if (db.recipeBookDao().findByPackId(pack.id) != null) return@forEach
            val library = json.decodeFromString(LibraryExportDto.serializer(), readText("$bundleFolder/packs/$folder/manifest.json") ?: return@forEach)
            library.books.forEach { book ->
                val bookId = db.recipeBookDao().insert(
                    RecipeBookEntity(
                        uid = book.uid,
                        name = book.name,
                        coverPhotoUri = book.coverPhotoFileName?.let { "packs/$folder/books/${book.uid}/$it" },
                        createdAt = System.currentTimeMillis(),
                        packId = pack.id,
                        packVersion = pack.version,
                        packSeries = pack.series
                    )
                )
                library.recipes.filter { it.recipeBookName == book.name }.forEach { insert(it, bookId, folder) }
            }
        }
    }

    private suspend fun insert(dto: RecipeExportDto, bookId: Long, folder: String) {
        val draft = dto.toDraft(bookId)
        val now = System.currentTimeMillis()
        val dao = db.recipeDao()
        val recipeId = dao.insertRecipe(
            RecipeEntity(
                uid = dto.uid,
                name = draft.name,
                categoryId = draft.categoryName?.let { category(it) },
                recipeBookId = bookId,
                difficulty = draft.difficulty.name,
                prepTimeMinutes = draft.prepTimeMinutes,
                cookTimeMinutes = draft.cookTimeMinutes,
                servings = draft.servings,
                notes = draft.notes,
                source = draft.source,
                isFavorite = draft.isFavorite,
                timesCooked = 0,
                createdAt = now,
                updatedAt = now,
                healthColor = dto.health?.colorLevel,
                healthDescription = dto.health?.description,
                healthFingerprint = dto.health?.fingerprint,
                healthAnalyzedAt = dto.health?.analyzedAt,
                nutritionCalories = dto.nutrition?.caloriesPerServing,
                nutritionProteinGrams = dto.nutrition?.proteinGrams,
                nutritionCarbsGrams = dto.nutrition?.carbsGrams,
                nutritionFatGrams = dto.nutrition?.fatGrams,
                nutritionFingerprint = dto.nutrition?.fingerprint,
                nutritionAnalyzedAt = dto.nutrition?.analyzedAt,
                origin = draft.origin,
                originCountry = draft.originCountry,
                tipsJson = RecipeExtrasJson.encodeTips(draft.tips),
                faqJson = RecipeExtrasJson.encodeFaq(draft.faq)
            )
        )
        var position = 0
        dao.insertIngredients(
            draft.ingredientGroups.flatMap { group ->
                group.ingredients.map { IngredientEntity(0, recipeId, group.name, position++, it.name, it.quantity, it.unit, it.optional) }
            }
        )
        dao.insertSteps(
            draft.stepGroups.flatMap { group -> group.instructions.mapIndexed { index, text -> StepEntity(0, recipeId, group.name, index + 1, text) } }
        )
        dao.insertPhotos(
            dto.photos.mapIndexed { index, photo ->
                RecipePhotoEntity(recipeId = recipeId, uri = "packs/$folder/recipes/${dto.uid}/${photo.fileName}", position = index, isCover = photo.isCover, uid = photo.uid)
            }
        )
        dao.insertUtensilCrossRefs(draft.utensilNames.distinct().map { RecipeUtensilCrossRef(recipeId, utensil(it)) })
    }

    private suspend fun category(name: String): Long =
        db.categoryDao().findByName(name)?.id ?: db.categoryDao().insert(CategoryEntity(name = name))

    private suspend fun utensil(name: String): Long =
        db.utensilDao().findByName(name)?.id ?: db.utensilDao().insert(UtensilEntity(name = name))

    // iOS moves the app's folder with every update, so the database keeps the path inside the bundle.
    private fun path(uri: String) = "file://$bundleFolder/$uri"

    private fun Recipe.withPhotoPaths() = copy(photos = photos.map { it.copy(uri = path(it.uri)) })

    private fun RecipeBookWithCount.toSummary() = RecipeBookSummary(
        id = book.id,
        name = book.name,
        coverPhotoUri = book.coverPhotoUri?.let(::path),
        recipeCount = recipeCount,
        packId = book.packId,
        packVersion = book.packVersion,
        isPinned = book.isPinned,
        packSeries = book.packSeries
    )
}
