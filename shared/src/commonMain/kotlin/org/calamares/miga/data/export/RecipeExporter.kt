package org.calamares.miga.data.export

import org.calamares.miga.appServices
import org.calamares.miga.nowMillis
import kotlin.uuid.Uuid
import okio.Buffer
import okio.BufferedSource
import okio.Sink
import okio.buffer
import okio.use
import org.calamares.miga.data.io.CountedSource
import org.calamares.miga.data.io.IOException
import org.calamares.miga.data.io.ZipReader
import org.calamares.miga.data.io.ZipWriter
import org.calamares.miga.data.io.limitedTo
import org.calamares.miga.data.local.savePhoto
import org.calamares.miga.data.local.AppFiles
import org.calamares.miga.TextId
import org.calamares.miga.data.model.BookDetails
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.data.model.HealthColorLevel
import org.calamares.miga.data.model.Recipe
import org.calamares.miga.data.model.RecipeBook
import org.calamares.miga.data.model.RecipePhoto
import org.calamares.miga.data.model.RecipeBookDraft
import org.calamares.miga.data.model.ShoppingStore
import org.calamares.miga.data.model.ShoppingTemplate
import org.calamares.miga.data.io.ReadLimits
import org.calamares.miga.data.io.TooLargeException
import org.calamares.miga.data.io.readTextAtMost
import org.calamares.miga.data.repository.RecipeRepository
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive
import org.calamares.miga.data.support.AppDispatchers

private const val MANIFEST = "manifest.json"

sealed interface RecipeImportResult {
    data class Success(val recipe: RecipeExportDto, val photos: List<RecipePhoto> = emptyList()) : RecipeImportResult

    /**
     * The file holds several recipes: an exported book or selection. Imported with
     * [RecipeExporter.importParsedLibrary], into a book chosen by the user or as its own book.
     */
    data class Collection(val parsed: LibraryImportParseResult.Success) : RecipeImportResult {
        /** Name of the book the recipes come from, when the file is a book export. */
        val bookName: String? get() = parsed.dto.books.singleOrNull()?.name
            ?: parsed.dto.recipes.map { it.recipeBookName }.distinct().singleOrNull()
    }

    data class Error(val reason: String) : RecipeImportResult
}

sealed interface LibraryImportResult {
    data class Success(val count: Int) : LibraryImportResult
    data class Error(val reason: String) : LibraryImportResult
}

sealed interface LibraryImportParseResult {
    /**
     * A validated backup. Photos are not read yet: they are streamed from [source] on import, with
     * [password] when the backup is encrypted (kept in memory only until the import ends).
     */
    data class Success(val dto: LibraryExportDto, val source: String, val isZip: Boolean, val password: CharArray? = null) : LibraryImportParseResult {
        override fun equals(other: Any?) = other is Success && other.source == source && other.dto == dto
        override fun hashCode() = source.hashCode()
    }
    data class Error(val reason: String) : LibraryImportParseResult
    /** The backup is encrypted: ask for its password ([wrongPassword] after a failed attempt). */
    data class NeedsPassword(val source: String, val wrongPassword: Boolean = false) : LibraryImportParseResult
}

/** The file is an encrypted backup and no password was given. */
private class PasswordRequiredException : IOException("Password required")

sealed interface PackImportResult {
    data class Success(val bookId: Long) : PackImportResult
    data class Error(val reason: String) : PackImportResult
}

/**
 * Import and export of recipes, books and full backups (JSON or ZIP with photos), plus sharing as
 * text and PDF.
 *
 * ZIP layout: `manifest.json` (a [RecipeExportDto] or a [LibraryExportDto]), book covers in
 * `books/<uid>/` and recipe photos in `recipes/<uid>/`.
 */
object RecipeExporter {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        // Otherwise fields equal to their default (such as "version") would be left out of the file.
        encodeDefaults = true
    }

    /**
     * Migrations of a single recipe JSON, indexed by source version: entry N turns version N into
     * version N + 1. Most steps only added optional fields with a default, so they do nothing.
     */
    private val recipeMigrations: List<(JsonObject) -> JsonObject> = listOf(
        { obj -> obj },
        { obj -> addUidIfMissing(obj) }, // v1 -> v2 added "uid".
        { obj -> obj },
        { obj -> obj },
        { obj -> obj }
    )

    /** Same as [recipeMigrations] for a full backup ([LibraryExportDto]). */
    private val libraryMigrations: List<(JsonObject) -> JsonObject> = listOf(
        { obj -> obj },
        { obj ->
            // v1 -> v2: every nested recipe needs its own "uid".
            val recipesArray = obj["recipes"] as? JsonArray ?: JsonArray(emptyList())
            JsonObject(obj + ("recipes" to JsonArray(recipesArray.map { addUidIfMissing(it.jsonObject) })))
        },
        { obj -> obj },
        { obj -> obj },
        { obj -> obj }
    )

    private fun addUidIfMissing(obj: JsonObject): JsonObject =
        if (obj.containsKey("uid")) obj else JsonObject(obj + ("uid" to JsonPrimitive(Uuid.random().toString())))

    private fun migrateJson(rawJson: String, migrations: List<(JsonObject) -> JsonObject>, currentVersion: Int): JsonObject {
        var obj = json.parseToJsonElement(rawJson).jsonObject
        var version = (obj["version"] as? JsonPrimitive)?.intOrNull ?: 0
        while (version < currentVersion) {
            obj = migrations.getOrElse(version) { { o: JsonObject -> o } }(obj)
            version++
        }
        return JsonObject(obj + ("version" to JsonPrimitive(version)))
    }

    /**
     * Renders a recipe as PDF into the exports folder and returns the file; see [FileExports],
     * which then offers to save or share it.
     */
    suspend fun writeRecipePdf(recipe: Recipe, onPage: (Int, Int) -> Unit): String =
        written(recipe.name, ".pdf") { printer().recipePdf(it, recipe, onPage) }

    /** Renders a whole book as PDF (cover, contents by category and recipes); see [writeRecipePdf]. */
    suspend fun writeBookPdf(book: RecipeBook, recipes: List<Recipe>, onPage: (Int, Int) -> Unit): String =
        written(book.name, ".pdf") { printer().bookPdf(it, book.name, book, recipes, onPage) }

    /** Renders several recipes (a selection) as one PDF with contents, like a book titled [title]. */
    suspend fun writeRecipesPdf(title: String, recipes: List<Recipe>, onPage: (Int, Int) -> Unit): String =
        written(title, ".pdf") { printer().bookPdf(it, title, null, recipes, onPage) }

    /** Draws [recipe] as a picture to share and saves it as a JPEG. */
    suspend fun writeRecipeImage(recipe: Recipe, accent: Int): String =
        written(recipe.name, ".jpg") { printer().recipeImage(it, recipe, accent) }

    private fun printer(): RecipePrinter = checkNotNull(appServices.printer) { "This phone does not draw recipes" }

    /** The exported file [name], as [write] leaves it; a cancelled or failed export leaves no file behind. */
    private suspend fun written(name: String, extension: String, write: (uri: String) -> Unit): String = withContext(AppDispatchers.io) {
        val file = AppFiles.cached("exports", sanitizeFileName(name) + extension)
        try {
            write(file)
        } catch (e: Exception) {
            AppFiles.delete(file)
            throw e
        }
        file
    }

    /**
     * Writes recipes as a Miga file to import them later on this or another phone: always a ZIP
     * with the photos (and the covers of the [books] exported). One recipe keeps the single recipe
     * format older versions import; several, books or a selection, the library format, which the
     * "From file" import of a book and the backup restore both read.
     */
    suspend fun writeMigaFile(
        fileName: String,
        books: List<RecipeBook>,
        recipes: List<Recipe>,
        singleRecipe: Boolean,
        onPhoto: (Int, Int) -> Unit,
        /**
         * A book or recipe sent to someone else ("Share"): a ".miga" file without what is personal
         * (favourites, ratings, the cooking journal), which [importSharedBook] and
         * [importSharedRecipe] merge on the other phone.
         */
        forSharing: Boolean = false,
        /** The sender's "Your name", saved as "shared by" on the book and its recipes; null to share unsigned. */
        sharedBy: String? = null
    ): String {
        val sender = sharedBy?.trim()?.take(60)?.ifEmpty { null }
        fun dto(recipe: Recipe) = recipe.toExportDto().let {
            if (forSharing) it.copy(isFavorite = false, rating = null, journal = emptyList(), sharedBy = sender) else it
        }
        fun bookDto(book: RecipeBook) = bookExportDto(book).let {
            if (forSharing) it.copy(sharedBy = sender, sharedAt = nowMillis()) else it
        }
        val manifest = if (singleRecipe) {
            json.encodeToString(dto(recipes.single()))
        } else {
            json.encodeToString(
                LibraryExportDto(
                    exportedAt = nowMillis(),
                    books = books.map { bookDto(it) },
                    recipes = recipes.map { dto(it) }
                )
            )
        }
        return written(fileName, if (forSharing) ".miga" else ".zip") { file ->
            writeZip(openToWrite(file), manifest, photoSourcesFor(if (singleRecipe) emptyList() else books, recipes), onPhoto)
        }
    }

    /**
     * Full backup of the app, always as a ZIP so the format does not depend on the content. With
     * [password] the whole ZIP is encrypted (see [BackupCrypto]).
     */
    suspend fun exportLibrary(
        destination: String,
        books: List<RecipeBook>,
        recipes: List<Recipe>,
        templates: List<ShoppingTemplate> = emptyList(),
        stores: List<ShoppingStore> = emptyList(),
        settings: SettingsBackupDto? = null,
        password: CharArray? = null
    ) = withContext(AppDispatchers.io) {
        val dto = LibraryExportDto(
            exportedAt = nowMillis(),
            books = books.map { bookExportDto(it, withPack = true) },
            recipes = recipes.map { it.toExportDto() },
            shoppingTemplates = templates.filter { !it.isPredefined }.map { TemplateBackupDto(it.name, it.items) },
            shoppingStores = stores.map { StoreBackupDto(it.name, it.argb, it.aisleOrder) },
            settings = settings
        )
        val content = json.encodeToString(dto)
        val photoSources = books.flatMap { book ->
            book.coverPhotoUri?.let { listOf("books/${book.uid}/cover.jpg" to it) } ?: emptyList()
        } + recipes.flatMap { recipe -> recipe.photos.mapIndexed { index, photo -> "recipes/${recipe.uid}/$index.jpg" to photo.uri } }
        val output = openToWrite(destination)
        writeZip(if (password != null) BackupCrypto.encrypt(output, password) else output, content, photoSources)
    }

    private fun openToWrite(uri: String): Sink = AppFiles.sink(uri) ?: throw IOException(L10n.str(R.string.couldnt_open_file))

    /**
     * Imports a Miga file (see [writeMigaFile]; plain JSON or ZIP with photos): one recipe, or an
     * exported book or selection as [RecipeImportResult.Collection].
     */
    suspend fun importRecipe(source: String, password: CharArray? = null): RecipeImportResult = withContext(AppDispatchers.io) {
        try {
            val manifest = try {
                readManifest(source, password)
            } catch (e: PasswordRequiredException) {
                return@withContext RecipeImportResult.Error(L10n.str(R.string.backup_encrypted_restore_in_settings))
            } ?: return@withContext RecipeImportResult.Error(L10n.str(R.string.couldnt_open_file))
            val text = manifest.text
                ?: return@withContext RecipeImportResult.Error(L10n.str(R.string.zip_file_doesnt_contain_manifest))
            // A book or a selection of recipes (see writeMigaFile) has a list of recipes.
            if (json.parseToJsonElement(text).jsonObject.containsKey("recipes")) {
                val library = json.decodeFromJsonElement(
                    LibraryExportDto.serializer(),
                    migrateJson(text, libraryMigrations, CURRENT_LIBRARY_SCHEMA_VERSION)
                )
                if (library.recipes.isEmpty()) return@withContext RecipeImportResult.Error(L10n.str(R.string.file_has_no_recipes))
                return@withContext RecipeImportResult.Collection(LibraryImportParseResult.Success(library, source, manifest.isZip, password))
            }
            val dto = json.decodeFromJsonElement(
                RecipeExportDto.serializer(),
                migrateJson(text, recipeMigrations, CURRENT_RECIPE_SCHEMA_VERSION)
            )
            val extracted = if (manifest.isZip) extractZipPhotos(source, photoPaths(listOf(dto)), password) else emptyMap()
            RecipeImportResult.Success(dto, resolvePhotos(dto.uid, dto.photos, extracted))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            coroutineContext.ensureActive()
            RecipeImportResult.Error(importErrorMessage(e, R.string.unknown_error))
        }
    }

    /** Reads and validates a backup (JSON or ZIP) without writing anything to the database. */
    suspend fun parseLibraryImport(source: String, password: CharArray? = null): LibraryImportParseResult = withContext(AppDispatchers.io) {
        try {
            val manifest = try {
                readManifest(source, password)
            } catch (e: PasswordRequiredException) {
                return@withContext LibraryImportParseResult.NeedsPassword(source)
            } catch (e: WrongBackupPasswordException) {
                return@withContext LibraryImportParseResult.NeedsPassword(source, wrongPassword = true)
            } catch (e: CorruptedBackupException) {
                return@withContext LibraryImportParseResult.Error(L10n.str(R.string.backup_damaged))
            } ?: return@withContext LibraryImportParseResult.Error(L10n.str(R.string.couldnt_open_file))
            val text = manifest.text
                ?: return@withContext LibraryImportParseResult.Error(L10n.str(R.string.zip_file_doesnt_contain_manifest))
            val dto = json.decodeFromJsonElement(
                LibraryExportDto.serializer(),
                migrateJson(text, libraryMigrations, CURRENT_LIBRARY_SCHEMA_VERSION)
            )
            LibraryImportParseResult.Success(dto, source, manifest.isZip, password)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            coroutineContext.ensureActive()
            LibraryImportParseResult.Error(importErrorMessage(e, R.string.file_isnt_valid_backup))
        }
    }

    /** Writes a backup already validated by [parseLibraryImport] into the database. */
    suspend fun importParsedLibrary(
        parsed: LibraryImportParseResult.Success,
        repository: RecipeRepository,
        /** Puts every recipe in this book instead of the books they came from (importing a book's file into another book). */
        targetBookId: Long? = null,
        /** Restores the installed packs of a full backup as packs instead of as normal books. */
        restorePacks: Boolean = false
    ): LibraryImportResult = withContext(AppDispatchers.io) {
        try {
            val dto = parsed.dto
            val wantedPaths = photoPaths(dto.recipes) + dto.books.mapNotNull { book ->
                book.coverPhotoFileName?.let { "books/${book.uid}/$it" }
            }
            val extracted = if (parsed.isZip) extractZipPhotos(parsed.source, wantedPaths, parsed.password) else emptyMap()
            fun coverOf(book: BookExportDto?): String? =
                book?.coverPhotoFileName?.let { extracted["books/${book.uid}/$it"] }

            val bookIdsByName = mutableMapOf<String, Long>()
            val packRecipeUids = mutableSetOf<String>()
            if (restorePacks && targetBookId == null) {
                dto.books.forEach { book ->
                    val packId = book.packId ?: return@forEach
                    val packRecipes = dto.recipes.filter { it.recipeBookName == book.name }
                    bookIdsByName[book.name] = repository.books.installOrUpdatePack(
                        packId = packId,
                        packVersion = book.packVersion ?: 0,
                        packSeries = book.packSeries,
                        bookName = book.name,
                        bookUid = book.uid,
                        bookCoverUri = coverOf(book),
                        recipes = packRecipes,
                        photosByUid = packRecipes.associate { it.uid to resolvePhotos(it.uid, it.photos, extracted) }
                    )
                    packRecipeUids += packRecipes.map { it.uid }
                }
            }
            dto.recipes.filter { it.uid !in packRecipeUids }.forEach { recipeDto ->
                val bookId = targetBookId ?: bookIdsByName.getOrPut(recipeDto.recipeBookName) {
                    val bookMeta = dto.books.find { it.name == recipeDto.recipeBookName }
                    repository.books.getOrCreateRecipeBookIdByName(recipeDto.recipeBookName, bookMeta?.uid, coverOf(bookMeta), bookMeta?.sharedBy, bookMeta?.sharedAt, bookMeta?.details ?: BookDetails())
                }
                val photos = resolvePhotos(recipeDto.uid, recipeDto.photos, extracted)
                val recipeId = repository.saveRecipe(recipeDto.toDraft(bookId, photos))
                applyHealthFromImport(repository, recipeId, recipeDto.health)
                applyJournalFromImport(repository, recipeId, recipeDto.journal)
                applyNutritionFromImport(repository, recipeId, recipeDto.nutrition)
                if (recipeDto.rating != null) repository.setRating(recipeId, recipeDto.rating)
            }
            if (targetBookId != null) return@withContext LibraryImportResult.Success(dto.recipes.size)
            // Books without recipes are restored too.
            dto.books.filter { it.name !in bookIdsByName }.forEach { bookMeta ->
                bookIdsByName[bookMeta.name] = repository.books.getOrCreateRecipeBookIdByName(bookMeta.name, bookMeta.uid, coverOf(bookMeta), bookMeta.sharedBy, bookMeta.sharedAt, bookMeta.details)
            }
            // Templates and supermarkets are only added when there is none with the same name.
            val existingTemplates = repository.shopping.observeShoppingTemplates().first().map { it.name.trim().lowercase() }.toSet()
            dto.shoppingTemplates.filter { it.name.trim().lowercase() !in existingTemplates }.forEach {
                repository.shopping.saveShoppingTemplate(it.name, it.items)
            }
            val existingStores = repository.shopping.observeShoppingStores().first().map { it.name.trim().lowercase() }.toSet()
            dto.shoppingStores.filter { it.name.trim().lowercase() !in existingStores }.forEach {
                repository.shopping.saveShoppingStore(ShoppingStore(0L, it.name, it.argb, it.aisleOrder))
            }
            LibraryImportResult.Success(dto.recipes.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            coroutineContext.ensureActive()
            LibraryImportResult.Error(importErrorMessage(e, R.string.unknown_error))
        }
    }

    /**
     * Installs or updates a pack downloaded from the catalogue (see PacksCatalogClient). Same ZIP
     * format as [writeMigaFile], but the book is identified by [packId] and updated in place by
     * [RecipeRepository.books.installOrUpdatePack] instead of being matched by name.
     */
    suspend fun importPackFromBytes(
        zipBytes: ByteArray,
        repository: RecipeRepository,
        packId: String,
        packVersion: Int,
        packSeries: String?
    ): PackImportResult = withContext(AppDispatchers.io) {
        try {
            if (!isZip(zipBytes)) return@withContext PackImportResult.Error(L10n.str(R.string.downloaded_file_isnt_valid_zip))
            val manifestText = ZipReader(Buffer().write(zipBytes)).use { readManifestEntry(it) }
                ?: return@withContext PackImportResult.Error(L10n.str(R.string.pack_doesnt_contain_manifest_json))
            val dto = json.decodeFromJsonElement(
                LibraryExportDto.serializer(),
                migrateJson(manifestText, libraryMigrations, CURRENT_LIBRARY_SCHEMA_VERSION)
            )
            val bookMeta = dto.books.firstOrNull()
                ?: return@withContext PackImportResult.Error(L10n.str(R.string.pack_doesnt_include_book_details))
            val coverPath = bookMeta.coverPhotoFileName?.let { "books/${bookMeta.uid}/$it" }
            val extracted = ZipReader(Buffer().write(zipBytes)).use { zip ->
                extractEntries(zip, photoPaths(dto.recipes) + listOfNotNull(coverPath))
            }
            val bookId = repository.books.installOrUpdatePack(
                packId = packId,
                packVersion = packVersion,
                packSeries = packSeries,
                bookName = bookMeta.name,
                bookUid = bookMeta.uid,
                bookCoverUri = coverPath?.let { extracted[it] },
                recipes = dto.recipes,
                photosByUid = dto.recipes.associate { it.uid to resolvePhotos(it.uid, it.photos, extracted) }
            )
            PackImportResult.Success(bookId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            coroutineContext.ensureActive()
            PackImportResult.Error(importErrorMessage(e, R.string.unknown_error))
        }
    }

    /**
     * Merges the books shared by someone else ([writeMigaFile] with forSharing; one or several)
     * into the same books here: each found by its uid (a new book otherwise, even if another one has
     * the same name), new recipes added and those that changed updated (only when the file's copy
     * is newer), so sending the file again works as a manual sync. Nothing is deleted and what is
     * personal here (favourite, rating, journal) stays.
     */
    suspend fun importSharedBook(
        parsed: LibraryImportParseResult.Success,
        repository: RecipeRepository
    ): SharedBookImportResult = withContext(AppDispatchers.io) {
        try {
            val dto = parsed.dto
            if (dto.books.isEmpty()) return@withContext SharedBookImportResult.Error(L10n.str(R.string.shared_file_not_a_book))
            val wantedPaths = photoPaths(dto.recipes) +
                dto.books.mapNotNull { book -> book.coverPhotoFileName?.let { "books/${book.uid}/$it" } }
            val extracted = if (parsed.isZip) extractZipPhotos(parsed.source, wantedPaths, parsed.password) else emptyMap()
            // Recipes name their book; one that names none of them goes into the first.
            val recipesByBook = dto.recipes.groupBy { recipe -> dto.books.firstOrNull { it.name == recipe.recipeBookName } ?: dto.books.first() }
            var firstBookId = 0L
            var added = 0
            var updated = 0
            var unchanged = 0
            dto.books.forEach { bookMeta ->
                val cover = bookMeta.coverPhotoFileName?.let { extracted["books/${bookMeta.uid}/$it"] }
                val existingBookId = repository.books.findSharedBookId(bookMeta.uid)
                val bookId = existingBookId
                    ?: repository.books.createBookWithUid(bookMeta.name, bookMeta.uid, cover, bookMeta.sharedBy, bookMeta.sharedAt, bookMeta.details)
                if (existingBookId != null && bookMeta.sharedBy != null) {
                    repository.books.setBookSharedBy(existingBookId, bookMeta.sharedBy, bookMeta.sharedAt)
                    repository.books.setBookDetails(existingBookId, bookMeta.details)
                }
                if (firstBookId == 0L) firstBookId = bookId
                recipesByBook[bookMeta].orEmpty().forEach { recipeDto ->
                    val existing = repository.books.findRecipeStateByUid(recipeDto.uid)
                    when {
                        existing == null -> {
                            val recipeId = repository.saveRecipe(
                                recipeDto.copy(isFavorite = false, sharedBy = recipeDto.sharedBy ?: bookMeta.sharedBy, createdAt = null, editedAt = null)
                                    .toDraft(bookId, resolvePhotos(recipeDto.uid, recipeDto.photos, extracted))
                            )
                            applyHealthFromImport(repository, recipeId, recipeDto.health)
                            applyNutritionFromImport(repository, recipeId, recipeDto.nutrition)
                            added++
                        }
                        existing.inLockedBook || recipeDto.updatedAt.let { it != null && existing.updatedAt >= it } -> unchanged++
                        else -> {
                            val photos = resolvePhotos(recipeDto.uid, recipeDto.photos, extracted)
                            repository.saveRecipe(
                                recipeDto.copy(isFavorite = existing.isFavorite, sharedBy = recipeDto.sharedBy ?: bookMeta.sharedBy)
                                    .toDraft(bookId, photos).copy(id = existing.id)
                            )
                            applyHealthFromImport(repository, existing.id, recipeDto.health)
                            applyNutritionFromImport(repository, existing.id, recipeDto.nutrition)
                            updated++
                        }
                    }
                }
            }
            SharedBookImportResult.Success(firstBookId, dto.books.first().name, added, updated, unchanged, bookCount = dto.books.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            coroutineContext.ensureActive()
            SharedBookImportResult.Error(importErrorMessage(e, R.string.unknown_error))
        }
    }

    /**
     * Saves a recipe shared alone ([writeMigaFile] with forSharing and one recipe), whose photos
     * [importRecipe] already copied. A recipe this phone already has (same uid) is updated where it
     * is, only when the shared copy is newer; otherwise it goes into [targetBookId] or a new book
     * named [newBookName]. Its "shared by" is kept, as for a shared book.
     */
    suspend fun importSharedRecipe(
        repository: RecipeRepository,
        dto: RecipeExportDto,
        photos: List<RecipePhoto>,
        targetBookId: Long?,
        newBookName: String?
    ): SharedRecipeImportResult = withContext(AppDispatchers.io) {
        try {
            val existing = repository.books.findRecipeStateByUid(dto.uid)
            if (existing != null && !existing.inLockedBook) {
                if (dto.updatedAt.let { it != null && existing.updatedAt >= it }) {
                    return@withContext SharedRecipeImportResult.Success(existing.id, existing.bookId, updated = false, unchanged = true)
                }
                repository.saveRecipe(dto.copy(isFavorite = existing.isFavorite).toDraft(existing.bookId, photos).copy(id = existing.id))
                applyHealthFromImport(repository, existing.id, dto.health)
                applyNutritionFromImport(repository, existing.id, dto.nutrition)
                return@withContext SharedRecipeImportResult.Success(existing.id, existing.bookId, updated = true, unchanged = false)
            }
            val bookId = targetBookId
                ?: repository.books.saveRecipeBook(RecipeBookDraft(name = newBookName?.trim()?.ifBlank { null } ?: L10n.str(R.string.shared_recipes_book), coverPhotoUri = null))
            val recipeId = repository.saveRecipe(dto.copy(isFavorite = false, createdAt = null, editedAt = null).toDraft(bookId, photos))
            applyHealthFromImport(repository, recipeId, dto.health)
            applyNutritionFromImport(repository, recipeId, dto.nutrition)
            SharedRecipeImportResult.Success(recipeId, bookId, updated = false, unchanged = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            coroutineContext.ensureActive()
            SharedRecipeImportResult.Error(importErrorMessage(e, R.string.unknown_error))
        }
    }

    /** Restores the dated personal notes included in an imported recipe. */
    suspend fun applyJournalFromImport(repository: RecipeRepository, recipeId: Long, journal: List<JournalNoteDto>) {
        journal.forEach { repository.addRecipeNote(recipeId, it.text, it.createdAt) }
    }

    /** Stores the AI health rating included in an imported recipe, if any. */
    suspend fun applyHealthFromImport(repository: RecipeRepository, recipeId: Long, health: RecipeHealthDto?) {
        if (health == null) return
        val colorLevel = runCatching { HealthColorLevel.valueOf(health.colorLevel) }.getOrDefault(HealthColorLevel.YELLOW)
        repository.saveHealthRating(recipeId, colorLevel, health.description, health.fingerprint, health.analyzedAt)
    }

    /** Stores the AI nutrition estimate included in an imported recipe, if any. */
    suspend fun applyNutritionFromImport(repository: RecipeRepository, recipeId: Long, nutrition: RecipeNutritionDto?) {
        if (nutrition == null) return
        repository.saveNutritionInfo(
            recipeId,
            nutrition.caloriesPerServing,
            nutrition.proteinGrams,
            nutrition.carbsGrams,
            nutrition.fatGrams,
            nutrition.fingerprint,
            nutrition.analyzedAt
        )
    }

    /** [withPack] only for the full backup: a shared book file is always imported as a normal book. */
    private fun bookExportDto(book: RecipeBook, withPack: Boolean = false) = BookExportDto(
        uid = book.uid,
        name = book.name,
        coverPhotoFileName = if (book.coverPhotoUri != null) "cover.jpg" else null,
        packId = book.packId.takeIf { withPack },
        packVersion = book.packVersion.takeIf { withPack },
        packSeries = book.packSeries.takeIf { withPack },
        sharedBy = book.sharedBy,
        sharedAt = book.sharedAt,
        description = book.description,
        author = book.author,
        coverColor = book.coverColor,
        coverEmoji = book.coverEmoji
    )

    private fun photoSourcesFor(books: List<RecipeBook>, recipes: List<Recipe>): List<Pair<String, String>> {
        val bookCover = books.mapNotNull { book -> book.coverPhotoUri?.let { "books/${book.uid}/cover.jpg" to it } }
        val recipePhotos = recipes.flatMap { recipe -> recipe.photos.mapIndexed { index, photo -> "recipes/${recipe.uid}/$index.jpg" to photo.uri } }
        return bookCover + recipePhotos
    }

    private fun photoPaths(recipes: List<RecipeExportDto>): List<String> =
        recipes.flatMap { recipe -> recipe.photos.map { "recipes/${recipe.uid}/${it.fileName}" } }

    /** Maps the photos of a recipe to the files extracted from the ZIP, skipping missing ones. */
    private fun resolvePhotos(recipeUid: String, photoDtos: List<PhotoExportDto>, extracted: Map<String, String>): List<RecipePhoto> =
        photoDtos.mapNotNull { photoDto ->
            extracted["recipes/$recipeUid/${photoDto.fileName}"]?.let { RecipePhoto(uri = it, isCover = photoDto.isCover, uid = photoDto.uid) }
        }

    private class Manifest(val text: String?, val isZip: Boolean)

    /**
     * Opens [source] as plain content: decrypted with [password] when it is an encrypted backup
     * (see [BackupCrypto]), as is otherwise. Throws [PasswordRequiredException] for an encrypted
     * file without a password.
     */
    private fun openPlain(source: String, password: CharArray?): BufferedSource? {
        val file = AppFiles.source(source)?.buffer() ?: return null
        try {
            if (!BackupCrypto.isEncrypted(file.start(BackupCrypto.signatureSize))) return file
            return BackupCrypto.decrypt(file, password ?: throw PasswordRequiredException()).buffer()
        } catch (e: Exception) {
            file.close()
            throw e
        }
    }

    /** The first [size] bytes, or as many as there are, without taking them out. */
    private fun BufferedSource.start(size: Int): ByteArray {
        request(size.toLong())
        return peek().readByteArray(minOf(size.toLong(), buffer.size))
    }

    /** Reads the JSON of a plain file, or the manifest of a ZIP, streaming instead of loading the whole file. */
    private fun readManifest(source: String, password: CharArray?): Manifest? = openPlain(source, password)?.use { file ->
        if (isZip(file.start(2))) {
            Manifest(readManifestEntry(ZipReader(file)), isZip = true)
        } else {
            Manifest(file.readTextAtMost(ReadLimits.MANIFEST_BYTES), isZip = false)
        }
    }

    private fun readManifestEntry(zip: ZipReader): String? {
        while (true) {
            val name = zip.next() ?: return null
            if (name == MANIFEST) return zip.content().buffer().readTextAtMost(ReadLimits.MANIFEST_BYTES)
        }
    }

    /** Streams the ZIP at [source] and copies the entries in [wanted] to internal storage. */
    private fun extractZipPhotos(source: String, wanted: Collection<String>, password: CharArray? = null): Map<String, String> {
        if (wanted.isEmpty()) return emptyMap()
        val file = openPlain(source, password) ?: return emptyMap()
        return ZipReader(file).use { extractEntries(it, wanted) }
    }

    /**
     * Copies the entries listed in [wanted] to internal storage and returns their new uris by ZIP
     * path. Entry names are only used as map keys, never as file paths, so a malicious ZIP cannot
     * write outside the photos folder.
     */
    private fun extractEntries(zip: ZipReader, wanted: Collection<String>): Map<String, String> {
        val wantedSet = wanted.toSet()
        val result = mutableMapOf<String, String>()
        var totalBytes = 0L
        try {
            while (true) {
                val name = zip.next() ?: break
                // Each name once: a repeated entry would only leave an orphan copy behind.
                if (name !in wantedSet || name in result) continue
                // ZIP sizes are declared by the file itself, so the bytes are counted while copying:
                // a crafted entry can expand ~1000 times and fill the storage.
                val remaining = ReadLimits.ZIP_TOTAL_BYTES - totalBytes
                val counted = CountedSource(zip.content().limitedTo(minOf(ReadLimits.ZIP_PHOTO_BYTES, remaining)))
                try {
                    AppFiles.savePhoto(counted)?.let { result[name] = it }
                } catch (e: TooLargeException) {
                    // Report the limit that was actually exceeded: one photo or the whole file.
                    throw if (remaining < ReadLimits.ZIP_PHOTO_BYTES) TooLargeException(ReadLimits.ZIP_TOTAL_BYTES) else e
                }
                totalBytes += counted.count
            }
        } catch (e: Throwable) {
            // Nothing references the photos copied so far: a failed import must not leave them behind.
            result.values.forEach { AppFiles.delete(it) }
            throw e
        }
        return result
    }

    /** Error text for a failed import; files over the size limits get a clear message. */
    private fun importErrorMessage(e: Throwable, fallback: TextId): String = when (e) {
        is TooLargeException -> L10n.str(R.string.file_too_large_to_import_x, e.limitMegabytes)
        // The phone ran out of memory.
        !is Exception -> L10n.str(R.string.file_too_large_to_import)
        else -> e.message ?: e::class.simpleName ?: L10n.str(fallback)
    }

    private fun isZip(bytes: ByteArray): Boolean =
        bytes.size >= 2 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()

    /** Writes the ZIP and closes [output], also when it fails. */
    private fun writeZip(output: Sink, manifestJson: String, photoSources: List<Pair<String, String>>, onPhoto: (Int, Int) -> Unit = { _, _ -> }) {
        val zip = ZipWriter(output)
        try {
            zip.add(MANIFEST, manifestJson.encodeToByteArray())
            photoSources.forEachIndexed { index, (path, photo) ->
                onPhoto(index + 1, photoSources.size)
                // A photo deleted outside the app must not abort the whole export.
                AppFiles.source(photo)?.use { zip.add(path, it) }
            }
        } catch (e: Throwable) {
            zip.abandon()
            throw e
        }
        zip.close()
    }

    /** Keeps letters (accents included), digits, dashes and underscores; spaces become underscores. */
    private fun sanitizeFileName(name: String): String =
        name.trim()
            .replace(Regex("(?![\\p{N}_ -])[^\\p{L}]"), "")
            .trim()
            .replace(" ", "_")
            .take(60)
            .ifBlank { L10n.str(R.string.file_name_recipe) }
}

/** Result of merging a shared book file, see [RecipeExporter.importSharedBook]. */
sealed interface SharedBookImportResult {
    /** [bookId] and [bookName] are those of the first book when the file held several ([bookCount]). */
    data class Success(val bookId: Long, val bookName: String, val added: Int, val updated: Int, val unchanged: Int, val bookCount: Int = 1) : SharedBookImportResult
    data class Error(val reason: String) : SharedBookImportResult
}

/** Result of saving a recipe shared alone, see [RecipeExporter.importSharedRecipe]. */
sealed interface SharedRecipeImportResult {
    data class Success(val recipeId: Long, val bookId: Long, val updated: Boolean, val unchanged: Boolean) : SharedRecipeImportResult
    data class Error(val reason: String) : SharedRecipeImportResult
}
