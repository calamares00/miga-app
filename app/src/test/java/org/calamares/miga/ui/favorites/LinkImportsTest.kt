package org.calamares.miga.ui.favorites

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.calamares.miga.MigaApp
import org.calamares.miga.data.ai.AiJobState
import org.calamares.miga.data.ai.AiProvider
import org.calamares.miga.data.local.entity.RecipeBookEntity
import org.calamares.miga.data.search.UrlImportOutcome
import org.calamares.miga.ui.editor.RecipeEditorViewModel
import org.calamares.miga.ui.editor.VisionState
import org.calamares.miga.ui.list.TestMigaApp
import org.calamares.miga.ui.navigation.Destinations
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Importing from Favourites: read first, the editor only with a recipe found. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = TestMigaApp::class)
class LinkImportsTest {

    private val app: MigaApp = ApplicationProvider.getApplicationContext()
    private lateinit var server: HttpServer
    private lateinit var base: String
    private var recipeHits = 0

    private val recipePage = """
        <html><head><script type="application/ld+json">
        {"@context":"https://schema.org","@type":"Recipe","name":"Salmorejo","recipeYield":"4",
         "recipeIngredient":["1 kg de tomates","200 g de pan"],
         "recipeInstructions":[{"@type":"HowToStep","text":"Tritura los tomates."},{"@type":"HowToStep","text":"Añade el pan."}]}
        </script></head><body></body></html>
    """.trimIndent()

    @Before
    fun start() = runBlocking {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/receta") { ex -> recipeHits++; reply(ex, recipePage) }
            createContext("/nada") { ex -> reply(ex, "<html><body><p>Hola</p></body></html>") }
            start()
        }
        base = "http://127.0.0.1:${server.address.port}"
        // Without the assistant: a page with no recipe has nothing to offer.
        AiProvider.entries.forEach { app.settingsRepository.setApiKey(it, "") }
        app.settingsRepository.setCustomBaseUrl("")
    }

    private fun reply(ex: com.sun.net.httpserver.HttpExchange, html: String) {
        val bytes = html.toByteArray()
        ex.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
        ex.sendResponseHeaders(200, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }

    @After
    fun stop() {
        LinkImports.cancel()
        server.stop(0)
    }

    private fun importAndWait(url: String): UrlImportOutcome {
        LinkImports.start(app, url, bookId = 1L)
        val deadline = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            val state = runBlocking { LinkImports.observe().first() }
            if (state is AiJobState.Finished) return state.result
            Thread.sleep(50)
        }
        throw AssertionError("The import did not finish")
    }

    @Test
    fun `a page without a recipe is only a message`() {
        val outcome = importAndWait("$base/nada")
        assertTrue(outcome.toString(), outcome is UrlImportOutcome.Error)
        assertFalse(LinkImports.isRunning())
    }

    @Test
    fun `a recipe found opens the editor filled, without reading the page again`() {
        val outcome = importAndWait("$base/receta")
        assertTrue(outcome.toString(), outcome is UrlImportOutcome.Found)
        val id = LinkImports.handOff(outcome)

        val bookId = runBlocking { app.database.recipeBookDao().insert(RecipeBookEntity(uid = "fav${System.nanoTime()}", name = "Web", coverPhotoUri = null, createdAt = 0L)) }
        val editor = RecipeEditorViewModel(app.repository, app.settingsRepository, Destinations.NEW_RECIPE_ID, bookId)
        editor.startUrlImport(app, "$base/receta", LinkImports.take(id))
        val deadline = System.currentTimeMillis() + 15_000
        while (editor.visionState.value !is VisionState.Loaded && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(50)
        }
        assertEquals("Salmorejo", editor.name)
        assertEquals(1, recipeHits)
        // Handed over once only.
        assertNull(LinkImports.take(id))
    }
}
