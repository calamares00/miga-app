package org.calamares.miga.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.calamares.miga.MigaApp
import org.calamares.miga.data.local.entity.SyncConnectionEntity
import org.calamares.miga.data.sync.BookCatalogDto
import org.calamares.miga.data.sync.BookSyncDto
import org.calamares.miga.data.sync.ChangesResponseDto
import org.calamares.miga.data.sync.OnlineBookPrefs
import org.calamares.miga.data.sync.OnlineFacetsDto
import org.calamares.miga.data.sync.OnlineRecipePageDto
import org.calamares.miga.data.sync.OnlineRecipeSummaryDto
import org.calamares.miga.data.sync.ServerBookDto
import org.calamares.miga.data.sync.ServerIdentityPrefs
import org.calamares.miga.data.sync.SyncMeDto
import org.calamares.miga.ui.books.PersonNameDialog
import org.calamares.miga.ui.books.RecipeBooksScreen
import org.calamares.miga.ui.books.RecipeBooksViewModel
import org.calamares.miga.ui.detail.RecipeDetailScreen
import org.calamares.miga.ui.detail.RecipeDetailViewModel
import org.calamares.miga.ui.list.RecipeListScreen
import org.calamares.miga.ui.list.RecipeListViewModel
import org.calamares.miga.ui.list.TestMigaApp
import org.calamares.miga.ui.online.OnlineBookScreen
import org.calamares.miga.ui.online.OnlineBookViewModel
import org.calamares.miga.ui.theme.MigaTheme
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.net.InetSocketAddress

/**
 * Books locked by the server, the online book menu, "Available on the server" and "What's your
 * name?", against a fake server, for review. Off in normal runs; recordRoborazziPlayDebug with MIGA_SHOTS_DIR.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = TestMigaApp::class, qualifiers = "es-rES-w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReadOnlyBooksShotsTest {

    @get:Rule
    val compose = createComposeRule()

    private val out: String? = System.getenv("MIGA_SHOTS_DIR")
    private val app: MigaApp = ApplicationProvider.getApplicationContext()
    private val json = Json { encodeDefaults = true }
    private val mb = 1024L * 1024

    private val catalog = listOf(
        ServerBookDto("postres", "Postres", coverColor = "PINK", coverEmoji = "🍰", recipeCount = 1, bytes = 4 * mb, followed = true, editable = false, editPolicy = "NOBODY"),
        ServerBookDto("grande", "Recetario grande", coverColor = "WINE", coverEmoji = "📚", recipeCount = 2850, bytes = 900 * mb, editable = false, onlineByDefault = true),
        ServerBookDto("bebes", "Comida para bebés", coverColor = "BLUE", coverEmoji = "🍼", recipeCount = 12, bytes = 9 * mb),
        ServerBookDto("navidad", "Navidad", coverColor = "TERRACOTTA", coverEmoji = "🎄", recipeCount = 19, bytes = 27 * mb, onlineByDefault = true)
    )

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { exchange ->
            val path = exchange.requestURI.path
            exchange.requestBody.readBytes()
            val (code, body) = when {
                path == "/sync/books" -> 200 to json.encodeToString(BookCatalogDto.serializer(), BookCatalogDto(true, false, catalog))
                path.startsWith("/sync/changes") -> 200 to json.encodeToString(ChangesResponseDto.serializer(), ChangesResponseDto(0))
                path.startsWith("/sync/online/books/grande/recipes") -> 200 to json.encodeToString(
                    OnlineRecipePageDto.serializer(),
                    OnlineRecipePageDto(
                        total = 3, limit = 50,
                        recipes = listOf(
                            OnlineRecipeSummaryDto("r1", "grande", "Arroz con leche", "Postres", "EASY", totalTimeMinutes = 50, servings = 4),
                            OnlineRecipeSummaryDto("r2", "grande", "Cocido madrileño", "Guisos", "MEDIUM", totalTimeMinutes = 180, servings = 6),
                            OnlineRecipeSummaryDto("r3", "grande", "Gazpacho", "Sopas", "EASY", totalTimeMinutes = 15, servings = 4)
                        )
                    )
                )
                path.startsWith("/sync/online/books/grande/facets") -> 200 to json.encodeToString(OnlineFacetsDto.serializer(), OnlineFacetsDto(total = 3))
                path == "/sync/me" -> 200 to json.encodeToString(SyncMeDto.serializer(), SyncMeDto("t1", "Móvil", null, "1.12.0"))
                else -> 404 to "{}"
            }
            val bytes = body.toByteArray()
            exchange.sendResponseHeaders(code, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        start()
    }

    @After
    fun stop() = server.stop(0)

    private fun shot(name: String) {
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        Thread.sleep(700)
        compose.waitForIdle()
        captureScreenRoboImage("$out/$name.png")
    }

    /** A connection with a locked downloaded book ("Postres", one recipe) and an online one. */
    private fun setUp(): Triple<Long, Long, Long> = runBlocking {
        val connectionId = app.database.syncConnectionDao().insert(
            SyncConnectionEntity(label = "Casa", serverUrl = "http://127.0.0.1:${server.address.port}", namespaceId = "casa", accessToken = "token", createdAt = 0, lastSyncedAt = 1)
        )
        val bookId = app.repository.sync.applyRemoteBookUpsert(
            connectionId, BookSyncDto("postres", "Postres", updatedAt = 1, coverColor = "PINK", coverEmoji = "🍰", editable = false)
        )!!
        // Written as the server would send it: the book is already locked for saveRecipe.
        app.repository.sync.applyRemoteRecipeUpsert(
            org.calamares.miga.data.sync.RecipeSyncDto(
                uid = "flan", bookUid = "postres", name = "Flan de huevo", categoryName = "Postres", difficulty = "EASY",
                servings = 4, updatedAt = 1, schema = 4,
                ingredientGroups = listOf(org.calamares.miga.data.export.IngredientGroupDto(null, listOf(org.calamares.miga.data.export.IngredientDto("Huevos", 4.0, null)))),
                stepGroups = listOf(org.calamares.miga.data.export.StepGroupDto(null, listOf("Bate los huevos con el azúcar.", "Cuece al baño maría 45 minutos.")))
            )
        )
        val onlineId = app.repository.online.addOnlineBook(connectionId, catalog[1])
        OnlineBookPrefs.storeCatalog(app, connectionId, catalog)
        OnlineBookPrefs.addKnown(app, connectionId, catalog.map { it.uid })
        Triple(connectionId, bookId, onlineId)
    }

    @Test
    fun readOnlyBook() {
        assumeTrue(out != null)
        val (_, bookId, _) = setUp()
        val viewModel = RecipeListViewModel(app.repository, bookId, app.settingsRepository)
        val recipeId = runBlocking { app.repository.getRecipesForBookOnce(bookId).single().id }
        val detail = RecipeDetailViewModel(app.repository, recipeId, app.settingsRepository)
        var page by mutableStateOf(0)
        compose.setContent {
            MigaTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize()) {
                    if (page == 0) RecipeListScreen(viewModel, {}, {}, {}, {}, {}, {}, {})
                    else RecipeDetailScreen(detail, onBack = {}, onEdit = {}, onOpenCookMode = { _, _ -> }, onOpenPhoto = { _, _ -> })
                }
            }
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Flan de huevo").fetchSemanticsNodes().isNotEmpty() }
        shot("1_libro_solo_lectura")
        page = 1
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Guardar copia en mi libro").fetchSemanticsNodes().isNotEmpty() }
        shot("2_receta_solo_lectura")
        compose.onNodeWithContentDescription("Más opciones").performClick()
        compose.onNodeWithText("Editar").performClick()
        shot("3_editar_solo_lectura")
    }

    @Test
    fun onlineBookMenu() {
        assumeTrue(out != null)
        val (_, _, onlineId) = setUp()
        val viewModel = OnlineBookViewModel(app.repository, onlineId, app.settingsRepository)
        compose.setContent {
            MigaTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize()) { OnlineBookScreen(viewModel, onBack = {}, onRecipeClick = {}) }
            }
        }
        shot("4_libro_en_linea")
        compose.onNodeWithContentDescription("Más opciones").performClick()
        shot("5_menu_libro_en_linea")
    }

    @Test
    fun libraryAndName() {
        assumeTrue(out != null)
        val (connectionId, _, _) = setUp()
        ServerIdentityPrefs.store(app, connectionId, SyncMeDto("t1", "Móvil", null, "1.12.0"))
        ServerIdentityPrefs.markAsked(app, connectionId)
        val viewModel = RecipeBooksViewModel(app.repository, app.settingsRepository)
        compose.setContent {
            MigaTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize()) { RecipeBooksScreen(viewModel, onBookClick = {}, onAddBookClick = {}, onEditBookClick = {}) }
            }
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Disponibles en el servidor (2)").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Disponibles en el servidor (2)").performScrollTo().performClick()
        compose.onNodeWithText("Navidad").performScrollTo()
        shot("7_disponibles_en_el_servidor")
        compose.onNodeWithText("Navidad").performScrollTo()
        compose.onNodeWithText("Disponibles en el servidor (2)").performScrollTo()
        compose.onAllNodesWithText("Añadir").onFirst().performClick()
        shot("8_anadir_libro")
    }

    /** At phone width the dialog window never settles under Robolectric (measureHierarchy keeps relaying out a text field). */
    @Test
    @Config(qualifiers = "es-rES-w320dp-h700dp-420dpi")
    fun personName() {
        assumeTrue(out != null)
        compose.setContent {
            MigaTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize()) {
                    PersonNameDialog("Casa", onSave = {}, onSkip = {})
                }
            }
        }
        shot("6_como_te_llamas")
    }
}
