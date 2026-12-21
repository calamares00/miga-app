package org.calamares.miga.ui.favorites

import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import org.calamares.miga.R
import org.calamares.miga.L10n
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.calamares.miga.MigaApp
import org.calamares.miga.ui.list.TestMigaApp
import org.calamares.miga.ui.theme.MigaTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** A horizontal swipe in Favourites moves between its sections, as in the books tab. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = TestMigaApp::class, qualifiers = "w411dp-h891dp-420dpi")
class FavoritesSwipeTest {

    @get:Rule
    val compose = createComposeRule()

    private val app: MigaApp = ApplicationProvider.getApplicationContext()
    private lateinit var viewModel: FavoritesViewModel
    private var selecting by mutableStateOf(false)

    @Before
    fun setUp() {
        viewModel = FavoritesViewModel(app.repository)
        compose.setContent {
            MigaTheme(darkTheme = false) {
                FavoritesTab(
                    viewModel = viewModel,
                    recipes = { Text("recipes") },
                    onRecipeClick = {},
                    onOpenSource = {},
                    onImport = { _, _ -> },
                    onOnlineRecipeClick = { _, _ -> },
                    selectingRecipes = selecting
                )
            }
        }
        compose.waitForIdle()
    }

    private fun swipe(left: Boolean) {
        compose.onAllNodes(isRoot())[0].performTouchInput { if (left) swipeLeft() else swipeRight() }
        compose.waitForIdle()
    }

    @Test
    fun `swiping walks the sections in order and stops at both ends`() {
        swipe(left = false)
        assertEquals(FavoritesFilter.ALL, viewModel.filter.value)
        FavoritesFilter.entries.drop(1).forEach { expected ->
            swipe(left = true)
            assertEquals(expected, viewModel.filter.value)
        }
        swipe(left = true)
        assertEquals(FavoritesFilter.entries.last(), viewModel.filter.value)
        swipe(left = false)
        assertEquals(FavoritesFilter.entries[FavoritesFilter.entries.size - 2], viewModel.filter.value)
    }

    @Test
    fun `tapping a chip moves the pages too, and selecting recipes stops the swipe`() {
        viewModel.setFilter(FavoritesFilter.CHANNELS)
        compose.waitForIdle()
        swipe(left = false)
        assertEquals(FavoritesFilter.RECIPES, viewModel.filter.value)

        selecting = true
        compose.waitForIdle()
        swipe(left = true)
        assertEquals(FavoritesFilter.RECIPES, viewModel.filter.value)
    }

    @Test
    fun `the title and the section chips stay put while the content swipes`() {
        val title = L10n.str(R.string.favourites_2)
        val before = compose.onNodeWithText(title).fetchSemanticsNode().boundsInRoot
        compose.mainClock.autoAdvance = false
        compose.onAllNodes(isRoot())[0].performTouchInput { down(center); moveBy(androidx.compose.ui.geometry.Offset(-width / 3f, 0f)) }
        compose.mainClock.advanceTimeBy(100)
        // Halfway through the swipe there is still one title, where it was.
        assertEquals(1, compose.onAllNodesWithText(title).fetchSemanticsNodes().size)
        assertEquals(before, compose.onNodeWithText(title).fetchSemanticsNode().boundsInRoot)
        compose.onAllNodes(isRoot())[0].performTouchInput { up() }
        compose.mainClock.autoAdvance = true
    }
}
