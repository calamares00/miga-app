package org.calamares.miga.ui.online

import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.calamares.miga.L10n
import org.calamares.miga.MigaApp
import org.calamares.miga.R
import org.calamares.miga.data.local.entity.SyncConnectionEntity
import org.calamares.miga.data.sync.OnlineFacetCountDto
import org.calamares.miga.data.sync.OnlineFacetsDto
import org.calamares.miga.data.sync.OnlineRecipePageDto
import org.calamares.miga.data.sync.OnlineRecipeSummaryDto
import org.calamares.miga.data.sync.ServerBookDto
import org.calamares.miga.ui.list.TestMigaApp
import org.calamares.miga.ui.theme.MigaTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.util.concurrent.CopyOnWriteArrayList

/**
 * An online book grouped by category: each one can be collapsed as in a downloaded book, and the
 * recipes of a collapsed one are not asked for.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = TestMigaApp::class, qualifiers = "w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OnlineBookGroupingTest {

    @get:Rule
    val compose = createComposeRule()

    private val app: MigaApp = ApplicationProvider.getApplicationContext()
    private val json = Json { encodeDefaults = true }

    /** In name order, as the server lists them; "Postres" takes more than a page. */
    private val recipes = (listOf("Caldo" to null, "Paella" to "Arroces", "Risotto" to "Arroces", "Sopa" to "Sopas") +
        (1..70).map { "Flan %02d".format(it) to "Postres" })
        .map { (name, category) -> OnlineRecipeSummaryDto(uid = name, bookUid = "grande", name = name, categoryName = category) }
        .sortedBy { it.name }

    /** The category of each request for recipes; null when it asked for all of them. */
    private val asked = CopyOnWriteArrayList<String?>()

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { exchange ->
            val params = exchange.requestURI.rawQuery.orEmpty().split("&").filter { "=" in it }
                .associate { it.substringBefore("=") to URLDecoder.decode(it.substringAfter("="), "UTF-8") }
            val category = params["category"]
            val matches = if (category == null) recipes else recipes.filter { it.categoryName.orEmpty() == category }
            val answer = when (exchange.requestURI.path) {
                "/sync/online/books/grande/recipes" -> {
                    asked += category
                    val offset = params["offset"]?.toInt() ?: 0
                    val limit = params["limit"]?.toInt() ?: 50
                    json.encodeToString(OnlineRecipePageDto.serializer(), OnlineRecipePageDto(matches.size, offset, limit, 1, matches.drop(offset).take(limit)))
                }
                "/sync/online/books/grande/facets" -> json.encodeToString(
                    OnlineFacetsDto.serializer(),
                    OnlineFacetsDto(matches.size, 1, matches.groupingBy { it.categoryName }.eachCount().map { (name, count) -> OnlineFacetCountDto(name, count) })
                )
                else -> null
            }
            val bytes = (answer ?: "{}").toByteArray()
            exchange.sendResponseHeaders(if (answer != null) 200 else 404, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        start()
    }

    @After
    fun stop() = server.stop(0)

    private fun open(collapsed: Set<String> = emptySet()): OnlineBookViewModel {
        val bookId = runBlocking {
            // The settings outlive each test.
            app.settingsRepository.setRecipesByCategory(true)
            val connectionId = app.database.syncConnectionDao().insert(
                SyncConnectionEntity(label = "Casa", serverUrl = "http://127.0.0.1:${server.address.port}", namespaceId = "casa", accessToken = "token", createdAt = 0, lastSyncedAt = 1)
            )
            app.repository.online.addOnlineBook(connectionId, ServerBookDto("grande", "Grande", recipeCount = recipes.size, updatedAt = 5))
            app.repository.books.observeRecipeBooks().first().single { it.name == "Grande" }.id
                .also { app.settingsRepository.setCollapsedCategories(it, collapsed) }
        }
        val viewModel = OnlineBookViewModel(app.repository, bookId, app.settingsRepository)
        compose.setContent {
            MigaTheme(darkTheme = false) { OnlineBookScreen(viewModel, onBack = {}, onRecipeClick = {}, onManageServerBooks = {}) }
        }
        waitUntil { viewModel.state.value.total == recipes.size && !viewModel.state.value.loading }
        return viewModel
    }

    /** Idle in each check: the main thread has to run for the answers and settings to arrive. */
    private fun waitUntil(condition: () -> Boolean) = compose.waitUntil(10_000) {
        compose.waitForIdle()
        condition()
    }

    private fun shown(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun titles(viewModel: OnlineBookViewModel) =
        viewModel.state.value.sections(viewModel.collapsed.value).map { it.category.name }

    @Test
    fun `a category collapses and opens again, and it is remembered`() {
        val viewModel = open()
        assertTrue(shown("Paella"))
        compose.onNodeWithText("Arroces").performClick()
        waitUntil { !shown("Paella") }
        assertTrue(shown("Arroces"))
        assertTrue(shown("Flan 01"))
        captureScreenRoboImage("src/test/snapshots/online_book_categories.png")
        waitUntil { runBlocking { app.settingsRepository.observeCollapsedCategories(viewModel.bookId).first() } == setOf("Arroces") }
        compose.onNodeWithText("Arroces").performClick()
        waitUntil { shown("Paella") }
    }

    @Test
    fun `a collapsed category is not loaded until it is opened`() {
        val viewModel = open(collapsed = setOf("Postres"))
        assertEquals(listOf("Arroces", "Postres", "Sopas", null), titles(viewModel))
        assertFalse("Postres" in asked)
        assertTrue(shown("Sopa"))
        compose.onNodeWithText("Postres").performClick()
        waitUntil { shown("Flan 01") }
        assertTrue("Postres" in asked)
    }

    @Test
    fun `scrolling loads every category, in order and without repeats`() {
        val viewModel = open()
        // Nothing after the category still loading is shown yet.
        assertEquals(listOf("Arroces", "Postres"), titles(viewModel))
        waitUntil {
            compose.onNode(hasScrollToIndexAction()).performScrollToIndex(viewModel.state.value.rows.size)
            viewModel.state.value.rows.size == recipes.size
        }
        assertEquals(listOf("Arroces", "Postres", "Sopas", null), titles(viewModel))
        assertEquals(recipes.map { it.uid }.toSet(), viewModel.state.value.rows.map { it.uid }.toSet())
    }

    @Test
    fun `the menu collapses all, and leaves a plain list`() {
        val viewModel = open()
        compose.onNodeWithContentDescription(L10n.str(R.string.more_options)).performClick()
        compose.onNodeWithText(L10n.str(R.string.collapse_all)).performClick()
        waitUntil { !shown("Paella") && titles(viewModel).size == 4 }

        compose.onNodeWithContentDescription(L10n.str(R.string.more_options)).performClick()
        compose.onNodeWithText(L10n.str(R.string.group_by_category)).performClick()
        waitUntil { !viewModel.state.value.grouped && !viewModel.state.value.loading }
        assertEquals("Caldo", viewModel.state.value.rows.first().name)
        assertTrue(shown("Caldo"))
        assertFalse(runBlocking { app.settingsRepository.observeRecipesByCategory().first() })
    }

    @Test
    fun `searching shows every category open`() {
        val viewModel = open(collapsed = setOf("Arroces"))
        assertFalse(shown("Paella"))
        viewModel.setText("a")
        waitUntil { shown("Paella") }
        assertFalse(viewModel.state.value.canCollapse)
    }
}
