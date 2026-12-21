package org.calamares.miga.ui.online

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.calamares.miga.L10n
import org.calamares.miga.MigaApp
import org.calamares.miga.R
import org.calamares.miga.data.local.entity.SyncConnectionEntity
import org.calamares.miga.data.sync.OnlineRecipePageDto
import org.calamares.miga.data.sync.OnlineRecipeSummaryDto
import org.calamares.miga.data.sync.ServerBookDto
import org.calamares.miga.data.sync.groupedByCategory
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

/** An online book grouped by category (miga-server 1.14.3), or as a plain list with an older server. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = TestMigaApp::class, qualifiers = "w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OnlineBookGroupingTest {

    @get:Rule
    val compose = createComposeRule()

    private val app: MigaApp = ApplicationProvider.getApplicationContext()
    private val json = Json { encodeDefaults = true }

    @Volatile private var knowsGroups = true

    private val rows = listOf("Arroz con leche" to "Postres", "Bizcocho" to "Postres", "Caldo" to null, "Paella" to "Arroces")
        .map { (name, category) -> OnlineRecipeSummaryDto(uid = name, bookUid = "grande", name = name, categoryName = category) }

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { exchange ->
            val grouped = knowsGroups && exchange.requestURI.query.orEmpty().contains("group=category")
            val page = OnlineRecipePageDto(rows.size, 0, 50, 1, if (grouped) groupedByCategory(rows) else rows, grouped)
            val found = exchange.requestURI.path == "/sync/online/books/grande/recipes"
            val answer = (if (found) json.encodeToString(OnlineRecipePageDto.serializer(), page) else "{}").toByteArray()
            exchange.sendResponseHeaders(if (found) 200 else 404, answer.size.toLong())
            exchange.responseBody.use { it.write(answer) }
        }
        start()
    }

    @After
    fun stop() = server.stop(0)

    private fun open(): OnlineBookViewModel {
        val bookId = runBlocking {
            val connectionId = app.database.syncConnectionDao().insert(
                SyncConnectionEntity(label = "Casa", serverUrl = "http://127.0.0.1:${server.address.port}", namespaceId = "casa", accessToken = "token", createdAt = 0, lastSyncedAt = 1)
            )
            app.repository.online.addOnlineBook(connectionId, ServerBookDto("grande", "Grande", recipeCount = rows.size, updatedAt = 5))
            app.repository.books.observeRecipeBooks().first().single { it.name == "Grande" }.id
        }
        val viewModel = OnlineBookViewModel(app.repository, bookId, app.settingsRepository)
        compose.setContent {
            MigaTheme(darkTheme = false) { OnlineBookScreen(viewModel, onBack = {}, onRecipeClick = {}, onManageServerBooks = {}) }
        }
        compose.waitUntil(10_000) { viewModel.state.value.rows.size == rows.size && !viewModel.state.value.loading }
        return viewModel
    }

    private fun names(viewModel: OnlineBookViewModel) = viewModel.state.value.rows.map { it.name }

    @Test
    fun `grouped by default, and the menu turns it off`() {
        val viewModel = open()
        assertTrue(viewModel.state.value.grouped)
        assertEquals(listOf("Paella", "Arroz con leche", "Bizcocho", "Caldo"), names(viewModel))
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Paella")).fetchSemanticsNodes().isNotEmpty() }

        compose.onNodeWithContentDescription(L10n.str(R.string.more_options)).performClick()
        compose.onNodeWithText(L10n.str(R.string.group_by_category)).performClick()
        // Idle in each check: the main thread has to run for the setting to be saved and read.
        compose.waitUntil(10_000) {
            compose.waitForIdle()
            !viewModel.state.value.grouped && !viewModel.state.value.loading
        }
        assertEquals(rows.map { it.name }, names(viewModel))
        assertFalse(runBlocking { app.settingsRepository.observeRecipesByCategory().first() })
    }

    @Test
    fun `an older server gives a plain list`() {
        knowsGroups = false
        val viewModel = open()
        assertFalse(viewModel.state.value.grouped)
        assertEquals(rows.map { it.name }, names(viewModel))
    }
}
