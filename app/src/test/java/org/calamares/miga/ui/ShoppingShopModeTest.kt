package org.calamares.miga.ui

import android.os.Looper
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureScreenRoboImage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.calamares.miga.L10n
import org.calamares.miga.MigaApp
import org.calamares.miga.R
import org.calamares.miga.data.model.Ingredient
import org.calamares.miga.data.model.ShoppingGrouping
import org.calamares.miga.ui.list.TestMigaApp
import org.calamares.miga.ui.shoppinglist.ShoppingListScreen
import org.calamares.miga.ui.shoppinglist.ShoppingListViewModel
import org.calamares.miga.ui.theme.MigaTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode

/** The shopping list at the shop: counter, tap to tick, "they didn't have it" and finishing. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = TestMigaApp::class, qualifiers = "w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShoppingShopModeTest {

    @get:Rule
    val compose = createComposeRule()

    private val app: MigaApp = ApplicationProvider.getApplicationContext()
    private lateinit var viewModel: ShoppingListViewModel

    @Before
    fun fill() = runBlocking {
        app.repository.shopping.clearShoppingList()
        app.settingsRepository.setShoppingGrouping(ShoppingGrouping.CATEGORIES)
        app.settingsRepository.setShoppingStoreId(0L)
        app.settingsRepository.updateShoppingMissing { emptySet() }
        app.repository.shopping.addShoppingListEntries(listOf(Ingredient("Tomates", 2.0, "kg"), Ingredient("Leche", null, null), Ingredient("Detergente", null, null)))
        viewModel = ShoppingListViewModel(app.repository, app.settingsRepository)
        compose.setContent { MigaTheme(darkTheme = false) { ShoppingListScreen(viewModel) } }
        waitForText(L10n.str(R.string.at_the_shop))
    }

    private fun count(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().size

    private fun waitForText(text: String) = compose.waitUntil(10_000) { count(text) > 0 }

    /**
     * Waits for a change that goes through the database: the view model resumes on the main
     * looper, which only runs here when idled (as in WebImportTest).
     */
    private fun eventually(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "Condition still not satisfied after 10 s" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(50)
        }
        compose.waitForIdle()
    }

    private fun items() = runBlocking { app.repository.shopping.observeShoppingList().first().flatMap { it.items } }

    @Test
    fun `at the shop a tap ticks and finishing clears the trolley`() {
        compose.onNodeWithText(L10n.str(R.string.at_the_shop)).performClick()
        waitForText(L10n.plural(R.plurals.x_left, 3))
        captureScreenRoboImage("src/test/snapshots/shopping_at_the_shop.png")

        compose.onNodeWithText("Leche").performClick()
        waitForText(L10n.plural(R.plurals.x_left, 2))
        eventually { items().single { it.name == "Leche" }.checked }

        compose.onNodeWithText(L10n.str(R.string.finish_shopping)).performClick()
        compose.onNodeWithText(L10n.str(R.string.finish)).performClick()
        eventually { items().none { it.name == "Leche" } }
        assertEquals(setOf("Tomates", "Detergente"), items().map { it.name }.toSet())
    }

    @Test
    fun `what they didn't have stays on the list after finishing`() {
        compose.onNodeWithText(L10n.str(R.string.at_the_shop)).performClick()
        waitForText(L10n.plural(R.plurals.x_left, 3))
        val tomatoes = items().single { it.name == "Tomates" }
        viewModel.setMissing(tomatoes, true)
        waitForText(L10n.plural(R.plurals.out_of_stock_x, 1))
        compose.onNodeWithText("Leche").performClick()
        waitForText(L10n.plural(R.plurals.x_left, 1))

        compose.onNodeWithText(L10n.str(R.string.finish_shopping)).performClick()
        compose.onNodeWithText(L10n.str(R.string.finish)).performClick()
        eventually { items().none { it.name == "Leche" } }
        assertEquals(setOf("Tomates", "Detergente"), items().filter { !it.checked }.map { it.name }.toSet())
        // Back on the list, nothing is marked as not available any more.
        eventually { count(L10n.str(R.string.not_available)) == 0 }
        assertEquals(emptySet<String>(), runBlocking { app.settingsRepository.observeShoppingMissing().first() })
    }

    @Test
    fun `ungrouped shows the items in the order they were added`() {
        viewModel.selectGrouping(ShoppingGrouping.NONE)
        waitForText(L10n.str(R.string.ungrouped))
        captureScreenRoboImage("src/test/snapshots/shopping_ungrouped.png")
    }
}
