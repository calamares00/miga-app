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
import org.calamares.miga.data.model.toDraft
import org.calamares.miga.ui.list.TestMigaApp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.util.Collections

/**
 * Books the server's admin locks (miga-server 1.12.0, `editable = false`): read only on the phone
 * like packs, the server's copy always wins, and older servers (no `editable`, no /sync/me) keep
 * everything as it was. Also who the phone is on the server (/sync/me) and the X-Miga-Device header.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = TestMigaApp::class)
class ReadOnlyBooksSyncTest {

    private val app: MigaApp = ApplicationProvider.getApplicationContext()
    private val repository = app.repository
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val requests: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val deviceHeaders: MutableList<String?> = Collections.synchronizedList(mutableListOf())
    private var books = listOf<ServerBookDto>()
    private var changes = ChangesResponseDto(latestRevision = 0)
    /** What PUT /sync/recipes/{uid} answers with a 409 (the server's copy); null applies it. */
    private var recipeConflict: RecipeSyncDto? = null
    /** The server knows people (1.12.0): /sync/me answers. */
    private var people = true
    private var personName: String? = null

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { exchange ->
            val path = exchange.requestURI.path
            requests += "${exchange.requestMethod} $path"
            deviceHeaders += exchange.requestHeaders.getFirst("X-Miga-Device")
            val body = exchange.requestBody.readBytes().decodeToString()
            val (code, answer) = when {
                path == "/sync/books" || path == "/sync/selection" ->
                    200 to json.encodeToString(BookCatalogDto.serializer(), BookCatalogDto(true, true, books))
                path.startsWith("/sync/changes") -> 200 to json.encodeToString(ChangesResponseDto.serializer(), changes)
                path == "/sync/me" && people -> 200 to me()
                path == "/sync/me/person" && people -> {
                    personName = json.decodeFromString(PersonNameRequest.serializer(), body).name
                    200 to me()
                }
                path.startsWith("/sync/recipes/") && exchange.requestMethod == "PUT" -> recipeConflict
                    ?.let { 409 to json.encodeToString(RecipeSyncDto.serializer(), it) }
                    ?: (200 to """{"revision":5}""")
                path.startsWith("/sync/books/") && path.endsWith("/content") -> 404 to "{}"
                path.startsWith("/sync/books/") -> 200 to """{"revision":5}"""
                else -> 404 to "{}"
            }
            val bytes = answer.toByteArray()
            exchange.sendResponseHeaders(code, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        start()
    }

    private fun me() = json.encodeToString(
        SyncMeDto.serializer(),
        SyncMeDto("t1", "Móvil de Ana", personName?.let { PersonDto("p1", it) }, "1.12.0")
    )

    @After
    fun stop() = server.stop(0)

    private suspend fun connection(): Long = app.database.syncConnectionDao().insert(
        SyncConnectionEntity(label = "Casa", serverUrl = "http://127.0.0.1:${server.address.port}", namespaceId = "casa", accessToken = "token", createdAt = 0, lastSyncedAt = 1)
    )

    /** A synced book with one recipe, "Flan", as the server sends it. */
    private suspend fun serverBook(connectionId: Long, editable: Boolean?): Long {
        val bookId = repository.sync.applyRemoteBookUpsert(connectionId, BookSyncDto("postres", "Postres", updatedAt = 10, editable = editable))!!
        repository.sync.applyRemoteRecipeUpsert(RecipeSyncDto(uid = "flan", bookUid = "postres", name = "Flan", difficulty = "EASY", servings = 4, updatedAt = 10, schema = 4))
        return bookId
    }

    @Test
    fun `the server says which books are read only, and an older server none`() = runBlocking {
        val connectionId = connection()
        val bookId = serverBook(connectionId, editable = false)
        val summary = repository.books.observeRecipeBooks().first().single { it.id == bookId }
        assertTrue(summary.readOnly)
        assertTrue(summary.isLocked)
        assertFalse(summary.acceptsRecipes)
        assertTrue("it can still be shared", summary.canBeShared)

        // Unlocked by the admin: a content-less revision with the same updatedAt.
        repository.sync.applyRemoteBookUpsert(connectionId, BookSyncDto("postres", "Postres", updatedAt = 10, editable = true))
        assertFalse(repository.books.getRecipeBookOnce(bookId)!!.readOnly)

        repository.sync.applyRemoteBookUpsert(connectionId, BookSyncDto("postres", "Postres", updatedAt = 10, editable = false))
        // An older server sends no `editable`: editable.
        repository.sync.applyRemoteBookUpsert(connectionId, BookSyncDto("postres", "Postres", updatedAt = 11))
        assertFalse(repository.books.getRecipeBookOnce(bookId)!!.readOnly)
    }

    @Test
    fun `a read only book cannot be changed from the phone, but personal things can`() = runBlocking {
        val connectionId = connection()
        val bookId = serverBook(connectionId, editable = false)
        val ownBook = repository.books.saveRecipeBook(RecipeBookDraft(name = "Mías", coverPhotoUri = null))
        val flan = repository.getRecipesForBookOnce(bookId).single()
        app.database.pendingSyncChangeDao().clearAllForConnection(connectionId)

        repository.saveRecipe(flan.toDraft().copy(name = "Flan de huevo"))
        repository.saveRecipe(emptyRecipeDraft(bookId).copy(name = "Natillas"))
        repository.deleteRecipe(flan.id)
        repository.moveRecipeToBook(flan.id, ownBook)
        repository.books.saveRecipeBook(RecipeBookDraft(id = bookId, name = "Otro nombre", coverPhotoUri = null))

        assertEquals(listOf("Flan"), repository.getRecipesForBookOnce(bookId).map { it.name })
        assertEquals("Postres", repository.books.getRecipeBookOnce(bookId)!!.name)
        assertTrue(repository.sync.getPendingSyncChanges(connectionId).isEmpty())

        // Nor moved into it.
        val mine = repository.saveRecipe(emptyRecipeDraft(ownBook).copy(name = "Tortilla"))
        repository.moveRecipeToBook(mine, bookId)
        assertEquals(ownBook, repository.getRecipesForBookOnce(ownBook).single().recipeBookId)

        // Favourite, rating and times cooked are personal.
        repository.toggleFavorite(flan.id, true)
        repository.setRating(flan.id, 5)
        repository.markCooked(flan.id)
        val after = repository.getRecipesForBookOnce(bookId).single()
        assertTrue(after.isFavorite)
        assertEquals(5, after.rating)
        assertEquals(1, after.timesCooked)
        assertTrue(repository.sync.getPendingSyncChanges(connectionId).isEmpty())

        // Stopping syncing makes it the user's own book: editable again.
        repository.sync.unlinkBookFromSyncConnection(bookId)
        assertFalse(repository.books.getRecipeBookOnce(bookId)!!.isLocked)
        repository.books.saveRecipeBook(RecipeBookDraft(id = bookId, name = "Otro nombre", coverPhotoUri = null))
        assertEquals("Otro nombre", repository.books.getRecipeBookOnce(bookId)!!.name)
    }

    @Test
    fun `the server's copy wins in a read only book, even when the phone's is newer`() = runBlocking {
        val connectionId = connection()
        val bookId = serverBook(connectionId, editable = true)
        val flan = repository.getRecipesForBookOnce(bookId).single()
        // The server already locked it (set first: saving starts a sync in the background).
        changes = ChangesResponseDto(latestRevision = 4, books = listOf(BookSyncDto("postres", "Postres", updatedAt = 10, editable = false, revision = 4)))
        recipeConflict = RecipeSyncDto(uid = "flan", bookUid = "postres", name = "Flan", difficulty = "EASY", servings = 4, updatedAt = 10, schema = 4)
        books = listOf(ServerBookDto("postres", "Postres", followed = true, editable = false, editPolicy = "NOBODY"))
        // Edited here before the lock arrived.
        repository.saveRecipe(flan.toDraft().copy(name = "Flan mío"))

        SyncEngine(repository).syncConnection(app, connectionId)

        assertTrue(repository.books.getRecipeBookOnce(bookId)!!.readOnly)
        // The upload got a 409 with the server's copy: the phone's edit is undone.
        assertTrue(requests.contains("PUT /sync/recipes/flan"))
        assertEquals("Flan", repository.getRecipesForBookOnce(bookId).single().name)
        assertTrue(repository.sync.getPendingSyncChanges(connectionId).isEmpty())
    }

    @Test
    fun `a new recipe refused with a tombstone stays on the phone without looping`() = runBlocking {
        val connectionId = connection()
        val bookId = serverBook(connectionId, editable = true)
        val uid = "natillas"
        // What miga-server 1.12.0 answers for a recipe created in a book its admin locked (set
        // first: saving starts a sync in the background).
        recipeConflict = RecipeSyncDto(
            uid = uid, bookUid = "postres", name = "Natillas", difficulty = "EASY", servings = 4,
            updatedAt = 20, deletedAt = System.currentTimeMillis(), unlinked = true, schema = 4
        )
        repository.saveRecipe(emptyRecipeDraft(bookId).copy(name = "Natillas", uid = uid))

        SyncEngine(repository).syncConnection(app, connectionId)

        assertTrue(repository.getRecipesForBookOnce(bookId).any { it.uid == uid })
        assertTrue(repository.sync.getPendingSyncChanges(connectionId).isEmpty())
    }

    @Test
    fun `the catalogue locks downloaded and online books`() = runBlocking {
        val connectionId = connection()
        val bookId = serverBook(connectionId, editable = null)
        repository.online.addOnlineBook(connectionId, ServerBookDto("grande", "Grande", editable = false))
        books = listOf(
            ServerBookDto("postres", "Postres", followed = true, editable = false, editPolicy = "MEMBERS"),
            ServerBookDto("grande", "Grande", editable = false, editPolicy = "NOBODY")
        )

        SyncEngine(repository).syncConnection(app, connectionId)

        assertTrue(repository.books.getRecipeBookOnce(bookId)!!.readOnly)
        assertTrue(repository.online.onlineBooks(connectionId).getValue("grande").readOnly)
        assertEquals(listOf("postres", "grande"), OnlineBookPrefs.catalog(app, connectionId).map { it.uid })

        // The admin lets everyone edit it again.
        books = listOf(ServerBookDto("postres", "Postres", followed = true), ServerBookDto("grande", "Grande"))
        SyncEngine(repository).syncConnection(app, connectionId)
        assertFalse(repository.books.getRecipeBookOnce(bookId)!!.readOnly)
    }

    @Test
    fun `the phone learns who it is on a server with people and sends its model`() = runBlocking {
        val connectionId = connection()
        SyncEngine(repository).syncConnection(app, connectionId)
        assertTrue(ServerIdentityPrefs.supported(app, connectionId))
        assertNull(ServerIdentityPrefs.personName(app, connectionId))
        assertTrue(ServerIdentityPrefs.shouldAsk(app, connectionId))

        val connection = repository.sync.getSyncConnectionOnce(connectionId)!!
        val result = SyncClient.setPersonName(connection, "  Ana ")
        assertEquals("Ana", personName)
        assertEquals("Ana", (result as SyncMeResult.Success).me.person?.name)

        assertTrue(deviceHeaders.isNotEmpty() && deviceHeaders.all { it == deviceModel })
    }

    @Test
    fun `an older server has no people so nothing is asked`() = runBlocking {
        people = false
        val connectionId = connection()
        SyncEngine(repository).syncConnection(app, connectionId)
        assertFalse(ServerIdentityPrefs.supported(app, connectionId))
        assertFalse(ServerIdentityPrefs.shouldAsk(app, connectionId))
        val connection = repository.sync.getSyncConnectionOnce(connectionId)!!
        assertEquals(SyncMeResult.Unsupported, SyncClient.setPersonName(connection, "Ana"))
    }

    @Test
    fun `the device header is the make and model, nothing else`() {
        assertEquals("Google Pixel 8", deviceModelName("Google", "Pixel 8"))
        assertEquals("Samsung SM-S911B", deviceModelName("samsung", "SM-S911B"))
        assertEquals("Xiaomi 14", deviceModelName("Xiaomi", "Xiaomi 14"))
        assertEquals("Fairphone FP5", deviceModelName("Fairphone", "FP5\n"))
        assertEquals("", deviceModelName(null, null))
        assertEquals(60, deviceModelName("Make", "x".repeat(100)).length)
    }
}
