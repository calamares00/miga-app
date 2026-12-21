package org.calamares.miga.data.repository

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.calamares.miga.data.allergens.Allergen
import org.calamares.miga.data.allergens.AllergenAnalysis
import org.calamares.miga.data.allergens.AllergenLevel
import org.calamares.miga.data.local.AppDatabase
import org.calamares.miga.data.local.PhotoStorage
import org.calamares.miga.data.local.entity.OnlineRecipeEntity
import org.calamares.miga.data.local.entity.OnlineRecipeMarkEntity
import org.calamares.miga.data.local.entity.RecipeBookEntity
import org.calamares.miga.data.model.Recipe
import org.calamares.miga.data.model.RecipeBook
import org.calamares.miga.data.support.AppDispatchers
import org.calamares.miga.data.sync.OnlineCachedPhoto
import org.calamares.miga.data.sync.OnlineRecipeDto
import org.calamares.miga.data.sync.OnlineRecipeSummaryDto
import org.calamares.miga.data.sync.ServerBookDto
import org.calamares.miga.data.sync.toRecipe
import org.calamares.miga.data.sync.toSummaryDto
import java.io.File

/** An online recipe kept on this phone (see [OnlineBooksRepository.cached]). */
data class CachedOnlineRecipe(val dto: OnlineRecipeDto, val photos: List<OnlineCachedPhoto>, val pinned: Boolean, val openedAt: Long)

/** The user's favourite and rating on an online recipe (see [OnlineBooksRepository.observeMarks]). */
data class OnlineRecipeMark(val uid: String, val isFavorite: Boolean, val rating: Int?, val summary: OnlineRecipeSummaryDto?)

/**
 * A favourite or rated recipe of an online book, with the book it is in (see
 * [OnlineBooksRepository.observeMarkedRecipes]): listed in Favourites and counted in the
 * statistics without a connection.
 */
data class OnlineMarkedRecipe(
    val bookId: Long,
    val bookName: String,
    val connectionId: Long,
    val summary: OnlineRecipeSummaryDto,
    val isFavorite: Boolean,
    val rating: Int?
)

/**
 * Which online recipes are dropped from this phone: the opened ones beyond the [keep] most recent.
 * Pinned ones ("Download to use offline") never go and do not count.
 */
object OnlineCachePolicy {
    const val MAX_RECIPES = 50

    data class Entry(val uid: String, val openedAt: Long, val pinned: Boolean)

    fun toEvict(entries: List<Entry>, keep: Int = MAX_RECIPES): List<String> =
        entries.filter { !it.pinned }.sortedByDescending { it.openedAt }.drop(keep.coerceAtLeast(0)).map { it.uid }
}

/**
 * Online books (miga-server 1.10.0): synced books browsed on the server instead of downloaded.
 * The phone keeps the book row ([RecipeBookEntity.isOnline]), the recipes opened lately with
 * their photos ([OnlineRecipeEntity]) and the user's favourites and ratings on them
 * ([OnlineRecipeMarkEntity]). Reached through [RecipeRepository.online].
 */
class OnlineBooksRepository internal constructor(private val db: AppDatabase) {

    private val dao = db.onlineRecipeDao()
    private val recipeBookDao = db.recipeBookDao()
    private val recipeDao = db.recipeDao()
    private val pendingSyncChangeDao = db.pendingSyncChangeDao()
    private val json = Json { ignoreUnknownKeys = true }
    private val photosSerializer = ListSerializer(OnlineCachedPhoto.serializer())

    // --- Books ---

    /** The online books of [connectionId], by uid. */
    suspend fun onlineBooks(connectionId: Long): Map<String, RecipeBook> =
        recipeBookDao.findBySyncConnectionId(connectionId).filter { it.isOnline }.associate { it.uid to it.toDomain() }

    /**
     * Shows the server book [dto] in the library as an online book: a new row, or the downloaded
     * book turned online (see [switchToOnline]). Returns the book's local id.
     */
    suspend fun addOnlineBook(connectionId: Long, dto: ServerBookDto): Long {
        val existing = recipeBookDao.findByUid(dto.uid)
        if (existing != null) {
            if (!existing.isOnline) switchToOnline(existing.id)
            updateOnlineBook(existing.id, dto)
            return existing.id
        }
        return recipeBookDao.insert(
            RecipeBookEntity(
                uid = dto.uid,
                name = dto.name,
                coverPhotoUri = null,
                createdAt = dto.updatedAt,
                updatedAt = dto.updatedAt,
                syncConnectionId = connectionId,
                description = dto.description,
                author = dto.author,
                coverColor = dto.coverColor?.takeIf { it.isNotBlank() },
                coverEmoji = dto.coverEmoji?.takeIf { it.isNotBlank() },
                isOnline = true,
                onlineRecipeCount = dto.recipeCount,
                readOnly = !dto.editable
            )
        )
    }

    /**
     * Brings an online book's row in step with the server's catalogue. Returns true when the
     * book changed since (its cover may have to be downloaded again).
     */
    suspend fun updateOnlineBook(bookId: Long, dto: ServerBookDto): Boolean {
        val book = recipeBookDao.getOnce(bookId) ?: return false
        val changed = dto.updatedAt > book.updatedAt
        recipeBookDao.update(
            book.copy(
                name = dto.name,
                updatedAt = maxOf(book.updatedAt, dto.updatedAt),
                description = dto.description,
                author = dto.author,
                coverColor = dto.coverColor?.takeIf { it.isNotBlank() },
                coverEmoji = dto.coverEmoji?.takeIf { it.isNotBlank() },
                onlineRecipeCount = dto.recipeCount,
                readOnly = !dto.editable
            )
        )
        return changed
    }

    /**
     * Turns a downloaded synced book into an online one: its recipes, photos and changes not
     * uploaded yet leave this phone; the row stays (name, cover), marked online. Upload pending
     * changes first. Returns false when the book is not a synced one.
     */
    suspend fun switchToOnline(bookId: Long): Boolean {
        val files = db.withTransaction {
            val book = recipeBookDao.getOnce(bookId) ?: return@withTransaction null
            if (book.syncConnectionId == null || book.packId != null) return@withTransaction null
            val recipes = recipeDao.getAllWithDetailsForBookOnce(bookId)
            val files = recipes.flatMap { details -> recipeDao.getPhotosOnce(details.recipe.id).map { it.uri } }
            pendingSyncChangeDao.clearForUids(recipes.map { it.recipe.uid })
            // Favourites and ratings are personal and never on the server: they stay as marks.
            recipes.map { it.toDomain() }.filter { it.isFavorite || it.rating != null }.forEach { recipe ->
                dao.putMark(
                    OnlineRecipeMarkEntity(
                        uid = recipe.uid,
                        bookUid = book.uid,
                        isFavorite = recipe.isFavorite,
                        rating = recipe.rating,
                        summaryJson = json.encodeToString(OnlineRecipeSummaryDto.serializer(), summaryOf(recipe, book.uid)),
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
            recipeDao.deleteAllForBook(bookId)
            recipeBookDao.update(book.copy(isOnline = true, onlineRecipeCount = maxOf(book.onlineRecipeCount, recipes.size)))
            files
        } ?: return false
        withContext(AppDispatchers.io) { files.forEach { PhotoStorage.deleteFile(it) } }
        return true
    }

    /** The book is downloaded again: from now on the normal sync keeps its recipes here. */
    suspend fun switchToDownloaded(bookId: Long) {
        val book = recipeBookDao.getOnce(bookId) ?: return
        if (book.isOnline) recipeBookDao.update(book.copy(isOnline = false))
    }

    /** An online book that left the server: the row, its kept recipes and marks go. */
    suspend fun removeOnlineBook(bookId: Long) {
        val book = recipeBookDao.getOnce(bookId) ?: return
        if (!book.isOnline) return
        recipeBookDao.delete(bookId)
        dropBookData(listOf(book.uid))
        book.coverPhotoUri?.let { PhotoStorage.deleteFile(it) }
    }

    /** Before a connection is removed: its online books have nothing to keep, so they go. */
    suspend fun removeOnlineBooksOfConnection(connectionId: Long) {
        recipeBookDao.findBySyncConnectionId(connectionId).filter { it.isOnline }.forEach { removeOnlineBook(it.id) }
    }

    /** Space a downloaded book takes on this phone: its photos and cover (text is small). */
    suspend fun localBytes(bookId: Long): Long = withContext(AppDispatchers.io) {
        val book = recipeBookDao.getOnce(bookId) ?: return@withContext 0L
        val uris = recipeDao.getAllWithDetailsForBookOnce(bookId).flatMap { details -> recipeDao.getPhotosOnce(details.recipe.id).map { it.uri } } +
            listOfNotNull(book.coverPhotoUri)
        uris.sumOf { uri -> fileOf(uri)?.length() ?: 0L }
    }

    /** Space the kept recipes of an online book take (their photos). */
    suspend fun cachedBytes(bookUid: String): Long = withContext(AppDispatchers.io) {
        dao.getAllCached().filter { it.bookUid == bookUid }
            .sumOf { entity -> decodePhotos(entity.photosJson).sumOf { fileOf(it.uri)?.length() ?: 0L } }
    }

    // --- Recipes kept on this phone ---

    suspend fun cached(uid: String): CachedOnlineRecipe? = dao.getCached(uid)?.let { entity ->
        runCatching { json.decodeFromString(OnlineRecipeDto.serializer(), entity.json) }.getOrNull()
            ?.let { CachedOnlineRecipe(it, decodePhotos(entity.photosJson), entity.pinned, entity.openedAt) }
    }

    fun observePinned(uid: String): Flow<Boolean> = dao.observeCached(uid).map { it?.pinned == true }

    /** Uids of the recipes of [bookUid] kept on this phone, to show them without a connection. */
    fun observeCachedUids(bookUid: String): Flow<Set<String>> = dao.observeCachedUids(bookUid).map { it.toSet() }

    /** The recipes of [bookUid] kept on this phone, as list rows (for when there is no connection). */
    suspend fun cachedSummaries(bookUid: String): List<OnlineRecipeSummaryDto> =
        dao.getAllCached().filter { it.bookUid == bookUid }
            .mapNotNull { runCatching { json.decodeFromString(OnlineRecipeDto.serializer(), it.json) }.getOrNull() }
            .map { summaryOf(it) }
            .sortedBy { it.name.lowercase() }

    /**
     * Keeps [dto] (opened now) with its photos, then drops the oldest kept recipes beyond the
     * limit (see [OnlineCachePolicy]) with their photo files. Photo files of [dto] no longer in
     * [photos] are deleted too.
     */
    suspend fun store(connectionId: Long, dto: OnlineRecipeDto, photos: List<OnlineCachedPhoto>, now: Long = System.currentTimeMillis()) {
        val previous = dao.getCached(dto.recipe.uid)
        dao.putCached(
            OnlineRecipeEntity(
                uid = dto.recipe.uid,
                connectionId = connectionId,
                bookUid = dto.recipe.bookUid,
                json = json.encodeToString(OnlineRecipeDto.serializer(), dto),
                photosJson = json.encodeToString(photosSerializer, photos),
                openedAt = now,
                pinned = previous?.pinned ?: false
            )
        )
        val kept = photos.map { it.uri }.toSet()
        val stale = previous?.let { decodePhotos(it.photosJson) }.orEmpty().map { it.uri }.filter { it !in kept }
        withContext(AppDispatchers.io) { stale.forEach { PhotoStorage.deleteFile(it) } }
        // A favourite keeps the summary it is listed with up to date.
        dao.getMark(dto.recipe.uid)?.let { dao.putMark(it.copy(summaryJson = json.encodeToString(OnlineRecipeSummaryDto.serializer(), summaryOf(dto)))) }
        evict()
    }

    /** Marks a kept recipe as opened now, for [OnlineCachePolicy]. */
    suspend fun touch(uid: String, now: Long = System.currentTimeMillis()) = dao.touch(uid, now)

    /** "Download to use offline": a pinned recipe is never dropped; unpinning lets it go in time. */
    suspend fun setPinned(uid: String, pinned: Boolean) {
        dao.setPinned(uid, pinned)
        if (!pinned) evict()
    }

    /** Drops a kept recipe the server no longer has, unless the user downloaded it. */
    suspend fun forgetIfNotPinned(uid: String) {
        val entity = dao.getCached(uid) ?: return
        if (entity.pinned) return
        deleteCached(listOf(entity))
    }

    /** Drops what is kept of the books with these uids: recipes, their photos and the marks. */
    suspend fun dropBookData(bookUids: Collection<String>) {
        if (bookUids.isEmpty()) return
        deleteCached(dao.getAllCached().filter { it.bookUid in bookUids })
        dao.deleteMarksForBooks(bookUids)
    }

    private suspend fun evict() {
        val all = dao.getAllCached()
        val gone = OnlineCachePolicy.toEvict(all.map { OnlineCachePolicy.Entry(it.uid, it.openedAt, it.pinned) }).toSet()
        deleteCached(all.filter { it.uid in gone })
    }

    private suspend fun deleteCached(entities: List<OnlineRecipeEntity>) {
        if (entities.isEmpty()) return
        dao.deleteCached(entities.map { it.uid })
        withContext(AppDispatchers.io) { entities.flatMap { decodePhotos(it.photosJson) }.forEach { PhotoStorage.deleteFile(it.uri) } }
    }

    // --- Favourites and ratings (personal, never uploaded) ---

    fun observeMarks(bookUid: String): Flow<Map<String, OnlineRecipeMark>> =
        dao.observeMarks(bookUid).map { list -> list.associate { it.uid to it.toMark() } }

    fun observeMark(uid: String): Flow<OnlineRecipeMark?> = dao.observeMark(uid).map { it?.toMark() }

    /** The marked recipes of the online books still in the library, sorted by name. */
    fun observeMarkedRecipes(): Flow<List<OnlineMarkedRecipe>> =
        combine(dao.observeAllMarks(), recipeBookDao.observeAllWithCounts()) { marks, books ->
            val online = books.map { it.book }.filter { it.isOnline && it.syncConnectionId != null }.associateBy { it.uid }
            marks.mapNotNull { entity ->
                val book = online[entity.bookUid] ?: return@mapNotNull null
                val mark = entity.toMark()
                val summary = mark.summary ?: return@mapNotNull null
                OnlineMarkedRecipe(book.id, book.name, book.syncConnectionId!!, summary, mark.isFavorite, mark.rating)
            }.sortedBy { it.summary.name.lowercase() }
        }

    suspend fun allMarks(): List<OnlineRecipeMark> = dao.getAllMarks().map { it.toMark() }

    suspend fun setFavorite(summary: OnlineRecipeSummaryDto, favorite: Boolean) =
        updateMark(summary) { it.copy(isFavorite = favorite) }

    suspend fun setRating(summary: OnlineRecipeSummaryDto, rating: Int?) =
        updateMark(summary) { it.copy(rating = rating) }

    private suspend fun updateMark(summary: OnlineRecipeSummaryDto, change: (OnlineRecipeMarkEntity) -> OnlineRecipeMarkEntity) {
        val current = dao.getMark(summary.uid)
            ?: OnlineRecipeMarkEntity(summary.uid, summary.bookUid, summaryJson = "", updatedAt = 0)
        val updated = change(current).copy(summaryJson = json.encodeToString(OnlineRecipeSummaryDto.serializer(), summary), updatedAt = System.currentTimeMillis())
        // Nothing left to remember: no row.
        if (!updated.isFavorite && updated.rating == null) dao.deleteMark(summary.uid) else dao.putMark(updated)
    }

    /** The list row of a whole recipe, allergens included (worked out as the recipe page does). */
    fun summaryOf(dto: OnlineRecipeDto): OnlineRecipeSummaryDto {
        val analysis = AllergenAnalysis.ofRecipe(dto.toRecipe(0, "", emptyList()))
        return dto.toSummaryDto().copy(
            allergens = Allergen.entries.filter { analysis.level(it) == AllergenLevel.CONTAINS }.map { it.name },
            mayContain = Allergen.entries.filter { analysis.level(it) == AllergenLevel.MAY_CONTAIN }.map { it.name }
        )
    }

    /** The list row of a downloaded recipe, before its book goes online (no cover: photos are deleted). */
    private fun summaryOf(recipe: Recipe, bookUid: String): OnlineRecipeSummaryDto {
        val analysis = AllergenAnalysis.ofRecipe(recipe)
        return OnlineRecipeSummaryDto(
            uid = recipe.uid,
            bookUid = bookUid,
            name = recipe.name,
            categoryName = recipe.categoryName,
            difficulty = recipe.difficulty.name,
            prepTimeMinutes = recipe.prepTimeMinutes,
            cookTimeMinutes = recipe.cookTimeMinutes,
            totalTimeMinutes = recipe.totalTimeMinutes,
            servings = recipe.servings,
            origin = recipe.origin,
            originCountry = recipe.originCountry,
            tags = recipe.tags,
            healthColor = recipe.healthRating?.color?.name,
            caloriesPerServing = recipe.nutritionInfo?.caloriesPerServing,
            allergens = Allergen.entries.filter { analysis.level(it) == AllergenLevel.CONTAINS }.map { it.name },
            mayContain = Allergen.entries.filter { analysis.level(it) == AllergenLevel.MAY_CONTAIN }.map { it.name },
            updatedAt = recipe.updatedAt
        )
    }

    private fun OnlineRecipeMarkEntity.toMark() = OnlineRecipeMark(
        uid, isFavorite, rating,
        runCatching { json.decodeFromString(OnlineRecipeSummaryDto.serializer(), summaryJson) }.getOrNull()
    )

    private fun decodePhotos(text: String): List<OnlineCachedPhoto> =
        runCatching { json.decodeFromString(photosSerializer, text) }.getOrDefault(emptyList())

    private fun fileOf(uri: String): File? = runCatching { File(java.net.URI(uri)) }.getOrNull()
}
