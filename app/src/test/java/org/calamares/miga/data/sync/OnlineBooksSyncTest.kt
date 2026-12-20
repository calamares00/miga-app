package org.calamares.miga.data.sync

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.calamares.miga.MigaApp
import org.calamares.miga.data.local.entity.SyncConnectionEntity
import org.calamares.miga.data.model.RecipeBookDraft
import org.calamares.miga.data.model.emptyRecipeDraft
import org.calamares.miga.data.repository.OnlineCachePolicy
import org.calamares.miga.ui.list.TestMigaApp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetSocketAddress
import java.net.URI
import java.util.Collections

/**
 * Online books (miga-server 1.10.0) against a small fake server: a book kept on the server leaves
 * only its row here, the sync never stores its recipes, the catalogue adds and removes online
 * books, and opened recipes are kept for offline use within the cache limit.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = TestMigaApp::class)
class OnlineBooksSyncTest {

    private val app: MigaApp = ApplicationProvider.getApplicationContext()
    private val repository = app.repository
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val requests: MutableList<String> = Collections.synchronizedList(mutableListOf())
    /** The server's books, as GET /sync/books answers. */
    private var books = listOf<ServerBookDto>()
    private var followNewBooks = true
    private var changes = ChangesResponseDto(latestRevision = 0)
    /** The server answers 503 to the online routes. */
    private var down = false

    private val recipe = OnlineRecipeDto(
        RecipeSyncDto(uid = "r1", bookUid = "grande", name = "Cocido", difficulty = "MEDIUM", servings = 6, updatedAt = 10, schema = 4),
        listOf(PhotoMetaDto("p1", "r1", isCover = true, contentType = "image/jpeg", updatedAt = 7))
    )

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { exchange ->
            val path = exchange.requestURI.path
            requests += "${exchange.requestMethod} ${exchange.requestURI}"
            exchange.requestBody.readBytes()
            val (code, answer) = when {
                down && (path.startsWith("/sync/online") || exchange.requestURI.query?.contains("w=") == true) -> 503 to "{}".toByteArray()
                path == "/sync/books" -> 200 to json.encodeToString(BookCatalogDto.serializer(), BookCatalogDto(true, followNewBooks, books)).toByteArray()
                path == "/sync/selection" -> 200 to json.encodeToString(BookCatalogDto.serializer(), BookCatalogDto(true, followNewBooks, books)).toByteArray()
                path.startsWith("/sync/changes") -> 200 to json.encodeToString(ChangesResponseDto.serializer(), changes).toByteArray()
                path == "/sync/online/recipes/r1" -> 200 to json.encodeToString(OnlineRecipeDto.serializer(), recipe).toByteArray()
                path == "/sync/recipes/r1/photos/p1" -> 200 to byteArrayOf(1, 2, 3, 4)
                else -> 404 to "{}".toByteArray()
            }
            exchange.sendResponseHeaders(code, answer.size.toLong())
            exchange.responseBody.use { it.write(answer) }
        }
        start()
    }

    @After
    fun stop() = server.stop(0)

    private suspend fun connection(): Long = app.database.syncConnectionDao().insert(
        SyncConnectionEntity(label = "Casa", serverUrl = "http://127.0.0.1:${server.address.port}", namespaceId = "casa", accessToken = "token", createdAt = 0, lastSyncedAt = 1)
    )

    private fun book(uid: String, followed: Boolean = false, onlineByDefault: Boolean = false, autoFollowed: Boolean = false, recipes: Int = 0) =
        ServerBookDto(uid, uid.replaceFirstChar { it.uppercase() }, recipeCount = recipes, followed = followed, onlineByDefault = onlineByDefault, autoFollowed = autoFollowed, updatedAt = 5)

    private suspend fun syncedBook(connectionId: Long, name: String, recipes: List<String>): Long {
        val bookId = repository.books.saveRecipeBook(RecipeBookDraft(name = name, coverPhotoUri = null))
        recipes.forEach { repository.saveRecipe(emptyRecipeDraft(bookId).copy(name = it)) }
        repository.sync.linkBookToSyncConnection(bookId, connectionId)
        return bookId
    }

    @Test
    fun `switching a downloaded book to online frees its recipes and keeps the book`() = runBlocking {
        val connectionId = connection()
        val bookId = syncedBook(connectionId, "Postres", listOf("Flan", "Natillas"))
        // Linking starts a sync in the background; waiting for it (one sync at a time) keeps its
        // catalogue, where this book is missing, from removing the book once it is online.
        SyncEngine(repository).syncConnection(app, connectionId)
        val flan = repository.getRecipesForBookOnce(bookId).single { it.name == "Flan" }
        repository.toggleFavorite(flan.id, true)
        repository.setRating(flan.id, 4)
        assertTrue(repository.online.switchToOnline(bookId))
        // The personal favourite and rating stay, by recipe uid.
        val mark = repository.online.allMarks().single()
        assertEquals(flan.uid, mark.uid)
        assertTrue(mark.isFavorite)
        assertEquals(4, mark.rating)
        assertEquals("Flan", mark.summary?.name)

        val book = repository.books.observeRecipeBooks().first().single { it.id == bookId }
        assertTrue(book.isOnline)
        assertFalse(book.acceptsRecipes)
        assertEquals(connectionId, book.syncConnectionId)
        assertTrue(repository.getRecipesForBookOnce(bookId).isEmpty())
        // Nothing of its recipes is left to upload.
        assertTrue(repository.sync.getPendingSyncChanges(connectionId).none { it.entityType == "RECIPE" })
        // Editing it is ignored, like a pack.
        repository.books.saveRecipeBook(RecipeBookDraft(id = bookId, name = "Otro", coverPhotoUri = null))
        assertEquals("Postres", repository.books.getRecipeBookOnce(bookId)?.name)

        // Downloaded again: an ordinary synced book.
        repository.online.switchToDownloaded(bookId)
        assertFalse(repository.books.getRecipeBookOnce(bookId)!!.isOnline)
    }

    @Test
    fun `the sync never stores recipes of an online book and follows the catalogue`() = runBlocking {
        val connectionId = connection()
        books = listOf(book("grande", recipes = 2850))
        repository.online.addOnlineBook(connectionId, books.single())
        changes = ChangesResponseDto(
            latestRevision = 3,
            recipes = listOf(RecipeSyncDto(uid = "r9", bookUid = "grande", name = "Paella", difficulty = "EASY", servings = 4, updatedAt = 1)),
            photos = listOf(PhotoMetaDto("p9", "r9", contentType = "image/jpeg", updatedAt = 1))
        )
        books = listOf(book("grande", recipes = 2851))

        SyncEngine(repository).syncConnection(app, connectionId)

        val summary = repository.books.observeRecipeBooks().first().single { it.name == "Grande" }
        assertTrue(summary.isOnline)
        assertEquals(2851, summary.recipeCount)
        assertTrue(repository.getAllRecipesOnce().none { it.uid == "r9" })
        assertTrue("its photo is not downloaded", requests.none { it.contains("/photos/p9") })

        // The book left the server: it leaves the library.
        books = emptyList()
        SyncEngine(repository).syncConnection(app, connectionId)
        assertTrue(repository.books.observeRecipeBooks().first().none { it.name == "Grande" })
    }

    @Test
    fun `a new book meant to stay on the server is added once as online`() = runBlocking {
        val connectionId = connection()
        books = listOf(book("grande", onlineByDefault = true, recipes = 10), book("normal"))
        SyncEngine(repository).syncConnection(app, connectionId)

        val online = repository.online.onlineBooks(connectionId)
        assertEquals(setOf("grande"), online.keys)

        // Removed by the user: not added again.
        repository.books.deleteRecipeBook(online.getValue("grande").id)
        SyncEngine(repository).syncConnection(app, connectionId)
        assertTrue(repository.online.onlineBooks(connectionId).isEmpty())
    }

    @Test
    fun `a downloaded book the server wants online, chosen by nobody here, is offered once`() = runBlocking {
        val connectionId = connection()
        val bookId = syncedBook(connectionId, "Grande", listOf("Cocido"))
        val uid = repository.books.getRecipeBookOnce(bookId)!!.uid
        books = listOf(book(uid, followed = true, onlineByDefault = true, autoFollowed = true), book("otro", followed = true, onlineByDefault = true))
        SyncEngine(repository).syncConnection(app, connectionId)
        assertEquals(setOf(uid), OnlineBookPrefs.offers(app, connectionId))

        OnlineBookPrefs.markOffered(app, connectionId, setOf(uid))
        SyncEngine(repository).syncConnection(app, connectionId)
        assertTrue(OnlineBookPrefs.offers(app, connectionId).isEmpty())
    }

    @Test
    fun `an opened recipe is kept with its photo and opens without a connection`() = runBlocking {
        val connectionId = connection()
        books = listOf(book("grande"))
        repository.online.addOnlineBook(connectionId, books.single())
        val connection = repository.sync.getSyncConnectionOnce(connectionId)!!
        val recipes = OnlineRecipes(repository, app)

        val fresh = recipes.open(connection, "r1") as OnlineOpenResult.Fresh
        val photo = fresh.recipe.photos.single()
        assertTrue(File(URI(photo.uri)).readBytes().contentEquals(byteArrayOf(1, 2, 3, 4)))
        assertTrue(requests.any { it.startsWith("GET /sync/recipes/r1/photos/p1?w=1080&v=7") })

        down = true
        val cached = recipes.open(connection, "r1")
        assertTrue(cached is OnlineOpenResult.Cached)
        assertEquals("Cocido", (cached as OnlineOpenResult.Cached).recipe.dto.recipe.name)
        assertEquals(listOf("r1"), repository.online.cachedSummaries("grande").map { it.uid })

        // Never opened and no connection: a clear failure.
        assertTrue(recipes.open(connection, "r2") is OnlineOpenResult.Failed)
    }

    @Test
    fun `favourites and ratings are kept on this phone by recipe uid`() = runBlocking {
        val summary = repository.online.summaryOf(recipe)
        repository.online.setFavorite(summary, true)
        repository.online.setRating(summary, 4)
        val mark = repository.online.observeMarks("grande").first().getValue("r1")
        assertTrue(mark.isFavorite)
        assertEquals(4, mark.rating)
        assertEquals("Cocido", mark.summary?.name)

        repository.online.setFavorite(summary, false)
        repository.online.setRating(summary, null)
        assertNull(repository.online.observeMarks("grande").first()["r1"])
    }

    @Test
    fun `downloaded recipes stay when older ones are dropped`() = runBlocking {
        fun dto(uid: String) = OnlineRecipeDto(RecipeSyncDto(uid = uid, bookUid = "grande", name = uid, difficulty = "EASY", servings = 1, updatedAt = 1))
        repository.online.store(1, dto("pinned"), emptyList(), now = 0)
        repository.online.setPinned("pinned", true)
        (1..OnlineCachePolicy.MAX_RECIPES + 2).forEach { repository.online.store(1, dto("r$it"), emptyList(), now = it.toLong()) }

        assertNotNull(repository.online.cached("pinned"))
        assertNull(repository.online.cached("r1"))
        assertNull(repository.online.cached("r2"))
        assertNotNull(repository.online.cached("r3"))

        // Removing the download lets it go with the next clean-up.
        repository.online.setPinned("pinned", false)
        assertNull(repository.online.cached("pinned"))
    }
}
