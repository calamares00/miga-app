package org.calamares.miga.data.sync

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.calamares.miga.MigaApp
import org.calamares.miga.data.export.toDraft
import org.calamares.miga.data.export.toExportDto
import org.calamares.miga.data.local.entity.SyncConnectionEntity
import org.calamares.miga.data.model.Ingredient
import org.calamares.miga.data.model.IngredientGroup
import org.calamares.miga.data.model.Recipe
import org.calamares.miga.data.model.RecipeBookDraft
import org.calamares.miga.data.model.RecipeFilter
import org.calamares.miga.data.model.SortOption
import org.calamares.miga.data.model.StepGroup
import org.calamares.miga.data.model.applyFilter
import org.calamares.miga.data.model.emptyRecipeDraft
import org.calamares.miga.data.model.toDraft
import org.calamares.miga.ui.list.TestMigaApp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.util.Collections

/**
 * The dates of a recipe (miga-server 1.14.0): created (never moves, the oldest known wins), last
 * edited (only its content counts) and published, on the phone, in the sync and in backups.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = TestMigaApp::class)
class RecipeDatesTest {

    private val app: MigaApp = ApplicationProvider.getApplicationContext()
    private val repository = app.repository
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private var changes = ChangesResponseDto(latestRevision = 0)
    private val pushed: MutableList<RecipeSyncDto> = Collections.synchronizedList(mutableListOf())

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { exchange ->
            val path = exchange.requestURI.path
            val body = exchange.requestBody.readBytes().decodeToString()
            val (code, answer) = when {
                path.startsWith("/sync/changes") -> 200 to json.encodeToString(ChangesResponseDto.serializer(), changes)
                path.startsWith("/sync/recipes/") && exchange.requestMethod == "PUT" -> {
                    pushed += json.decodeFromString(RecipeSyncDto.serializer(), body)
                    200 to """{"revision":5}"""
                }
                else -> 404 to "{}"
            }
            val bytes = answer.toByteArray()
            exchange.sendResponseHeaders(code, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        start()
    }

    @After
    fun stop() = server.stop(0)

    private suspend fun connection(): Long = app.database.syncConnectionDao().insert(
        SyncConnectionEntity(label = "Casa", serverUrl = "http://127.0.0.1:${server.address.port}", namespaceId = "casa", accessToken = "token", createdAt = 0, lastSyncedAt = 1)
    )

    private fun flan(createdAt: Long?, updatedAt: Long = 1000, editedAt: Long? = null, publishedAt: Long? = null) = RecipeSyncDto(
        uid = "flan", bookUid = "postres", name = "Flan", difficulty = "EASY", servings = 4, schema = RECIPE_SYNC_SCHEMA,
        createdAt = createdAt, editedAt = editedAt, publishedAt = publishedAt, updatedAt = updatedAt
    )

    private suspend fun stored(uid: String = "flan") = app.database.recipeDao().findByUid(uid)!!

    private suspend fun recipe(id: Long): Recipe = repository.observeRecipe(id).first()!!

    @Test
    fun `the server's dates are taken and the oldest creation date stays`() = runBlocking {
        val connectionId = connection()
        repository.sync.applyRemoteBookUpsert(connectionId, BookSyncDto("postres", "Postres", updatedAt = 10))
        repository.sync.applyRemoteRecipeUpsert(flan(createdAt = 500, editedAt = 900, publishedAt = 50))
        assertEquals(listOf(500L, 900L, 50L), stored().let { listOf(it.createdAt, it.editedAt, it.publishedAt) })

        repository.sync.applyRemoteRecipeUpsert(flan(createdAt = 700, updatedAt = 1100))
        assertEquals(listOf(500L, 900L, 50L), stored().let { listOf(it.createdAt, it.editedAt, it.publishedAt) })

        repository.sync.applyRemoteRecipeUpsert(flan(createdAt = 300, updatedAt = 1200))
        assertEquals(300L, stored().createdAt)

        // An older server sends none: nothing is lost.
        repository.sync.applyRemoteRecipeUpsert(flan(createdAt = null, updatedAt = 1300))
        assertEquals(listOf(300L, 900L, 50L), stored().let { listOf(it.createdAt, it.editedAt, it.publishedAt) })
    }

    @Test
    fun `an older creation date on the phone is sent once, not as an edit`() = runBlocking {
        val connectionId = connection()
        repository.sync.applyRemoteBookUpsert(connectionId, BookSyncDto("postres", "Postres", updatedAt = 10))
        repository.sync.applyRemoteRecipeUpsert(flan(createdAt = 200))
        changes = ChangesResponseDto(latestRevision = 3, recipes = listOf(flan(createdAt = 800)))
        assertTrue(SyncEngine(repository).syncConnection(app, connectionId) is SyncOutcome.Success)
        assertEquals(1, pushed.size)
        assertEquals(200L, pushed.single().createdAt)
        assertEquals(1000L, pushed.single().updatedAt)
        assertNull(pushed.single().editedAt)

        changes = ChangesResponseDto(latestRevision = 5, recipes = listOf(flan(createdAt = 200)))
        SyncEngine(repository).syncConnection(app, connectionId)
        // An older server, without dates, is told nothing.
        changes = ChangesResponseDto(latestRevision = 6, recipes = listOf(flan(createdAt = null)))
        SyncEngine(repository).syncConnection(app, connectionId)
        assertEquals(1, pushed.size)
    }

    @Test
    fun `a book locked by the server takes its dates and sends none`() = runBlocking {
        val connectionId = connection()
        repository.sync.applyRemoteBookUpsert(connectionId, BookSyncDto("postres", "Postres", updatedAt = 10, editable = false))
        repository.sync.applyRemoteRecipeUpsert(flan(createdAt = 200))
        changes = ChangesResponseDto(latestRevision = 3, recipes = listOf(flan(createdAt = 800)))
        SyncEngine(repository).syncConnection(app, connectionId)
        assertEquals(800L, stored().createdAt)
        assertEquals(0, pushed.size)
    }

    @Test
    fun `only a change of the content counts as an edit`() = runBlocking {
        val bookId = repository.books.saveRecipeBook(RecipeBookDraft(name = "Casa", coverPhotoUri = null))
        val id = repository.saveRecipe(
            emptyRecipeDraft(bookId).copy(
                name = "Tortilla ", tagNames = listOf("Rápida", "Cena"), publishedAt = 40,
                ingredientGroups = listOf(IngredientGroup(null, listOf(Ingredient("huevos ", 3.0, " ")))),
                stepGroups = listOf(StepGroup(null, listOf(" Cuaja la tortilla.")))
            )
        )
        val created = recipe(id)
        assertNull(created.editedAt)

        repository.setRating(id, 5)
        repository.saveRecipe(created.toDraft().copy(isFavorite = true))
        assertNull(recipe(id).editedAt)

        repository.saveRecipe(created.toDraft().copy(servings = 6))
        val edited = recipe(id)
        assertNotNull(edited.editedAt)
        assertEquals(created.createdAt, edited.createdAt)
        assertEquals(40L, edited.publishedAt)

        // Saved again without changes, the edit keeps its date.
        Thread.sleep(5)
        repository.saveRecipe(edited.toDraft())
        assertEquals(edited.editedAt, recipe(id).editedAt)
    }

    @Test
    fun `a backup keeps the dates`() = runBlocking {
        val bookId = repository.books.saveRecipeBook(RecipeBookDraft(name = "Casa", coverPhotoUri = null))
        val id = repository.saveRecipe(emptyRecipeDraft(bookId).copy(name = "Sopa", createdAt = 100, editedAt = 300, publishedAt = 50))
        val dto = recipe(id).toExportDto()
        assertEquals(listOf(100L, 300L, 50L), listOf(dto.createdAt, dto.editedAt, dto.publishedAt))
        val restored = recipe(repository.saveRecipe(dto.copy(uid = "otra").toDraft(bookId)))
        assertEquals(listOf(100L, 300L, 50L), listOf(restored.createdAt, restored.editedAt, restored.publishedAt))
    }

    @Test
    fun `lists sort by date with the undated last`() = runBlocking {
        val bookId = repository.books.saveRecipeBook(RecipeBookDraft(name = "Casa", coverPhotoUri = null))
        suspend fun add(name: String, created: Long, published: Long?, edited: Long?) =
            recipe(repository.saveRecipe(emptyRecipeDraft(bookId).copy(name = name, createdAt = created, publishedAt = published, editedAt = edited)))
        val recipes = listOf(add("Zarzuela", 1, null, null), add("Arroz", 2, null, 5), add("Bizcocho", 3, 10, null), add("Crema", 4, 20, 9))
        fun names(sort: SortOption) = recipes.applyFilter(RecipeFilter(sortOption = sort)).map { it.name }
        assertEquals(listOf("Crema", "Bizcocho", "Arroz", "Zarzuela"), names(SortOption.PUBLISHED))
        assertEquals(listOf("Crema", "Arroz", "Bizcocho", "Zarzuela"), names(SortOption.EDITED))
        assertEquals(listOf("Crema", "Bizcocho", "Arroz", "Zarzuela"), names(SortOption.RECENT))

        val rows = recipes.map { OnlineRecipeSummaryDto(uid = it.uid, bookUid = "b", name = it.name, createdAt = it.createdAt, editedAt = it.editedAt, publishedAt = it.publishedAt) }
        assertEquals(listOf("Crema", "Bizcocho", "Arroz", "Zarzuela"), OnlineSort.PUBLISHED.sorted(rows).map { it.name })
        assertEquals(listOf("Arroz", "Bizcocho", "Crema", "Zarzuela"), OnlineSort.NAME.sorted(rows).map { it.name })
    }

    @Test
    fun `the order travels in the online query, not by name`() {
        assertEquals("", OnlineQuery(sort = OnlineSort.NAME).toQueryString())
        assertEquals("sort=published&offset=0", OnlineQuery(sort = OnlineSort.PUBLISHED).toQueryString(0))
        assertEquals(OnlineSort.EDITED, RecipeFilter(query = "arroz", sortOption = SortOption.EDITED).toOnlineQuery()!!.sort)
        assertEquals(false, OnlineQuery(sort = OnlineSort.EDITED).hasFilters)
    }
}
