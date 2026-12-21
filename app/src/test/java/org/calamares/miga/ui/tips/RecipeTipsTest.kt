package org.calamares.miga.ui.tips

import androidx.compose.runtime.remember
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureScreenRoboImage
import kotlinx.coroutines.runBlocking
import org.calamares.miga.MigaApp
import org.calamares.miga.data.local.entity.RecipeBookEntity
import org.calamares.miga.data.model.Ingredient
import org.calamares.miga.data.model.IngredientGroup
import org.calamares.miga.data.model.RecipeTip
import org.calamares.miga.data.model.StepGroup
import org.calamares.miga.data.model.emptyRecipeDraft
import org.calamares.miga.ui.detail.RecipeDetailPager
import org.calamares.miga.ui.detail.RecipeDetailViewModel
import org.calamares.miga.ui.list.TestMigaApp
import org.calamares.miga.ui.theme.MigaTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A recipe shows the tips that help with it, and they open in a sheet. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = TestMigaApp::class, qualifiers = "w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RecipeTipsTest {

    @get:Rule
    val compose = createComposeRule()

    private val app: MigaApp = ApplicationProvider.getApplicationContext()

    @Test
    fun `a recipe with aubergine offers Miga's tips`() {
        open(emptyList())
        openTips("that may help you")
        waitFor("Aubergine that doesn't soak up oil")
        assertTrue(shown("MIGA TIP"))
        assertFalse(shown("FROM THE RECIPE"))
        captureScreenRoboImage("src/test/snapshots/recipe_tips_sheet.png")
    }

    @Test
    fun `the recipe's own tips come first and say so`() {
        open(listOf(RecipeTip("Salt the halves", "Leave them ten minutes and dry them.")))
        compose.onNodeWithText("1 tip from this recipe").performScrollTo()
        captureScreenRoboImage("src/test/snapshots/recipe_own_tips_row.png")
        openTips("from this recipe")
        waitFor("Salt the halves")
        assertTrue(shown("FROM THE RECIPE"))
        // No category was given: the default one is not shown.
        assertFalse(shown("KITCHEN TOOLS"))
        assertTrue(shown("Source: Grandma"))
        assertTrue(shown("These may help too"))
        assertTrue(shown("Aubergine that doesn't soak up oil"))
        captureScreenRoboImage("src/test/snapshots/recipe_own_tips_sheet.png")
    }

    private fun shown(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    private fun waitFor(text: String) = compose.waitUntil(10_000) { shown(text) }

    private fun openTips(row: String) {
        compose.onNodeWithText(row, substring = true).performScrollTo().performClick()
    }

    private fun open(tips: List<RecipeTip>) {
        val recipeId = runBlocking {
            val bookId = app.database.recipeBookDao().insert(RecipeBookEntity(uid = "book", name = "Familia", coverPhotoUri = null, createdAt = 0L))
            app.repository.saveRecipe(
                emptyRecipeDraft(bookId).copy(
                    name = "Stuffed aubergines",
                    source = "Grandma",
                    tips = tips,
                    ingredientGroups = listOf(IngredientGroup(null, listOf(Ingredient("aubergines", 2.0, null), Ingredient("minced beef", 300.0, "g")))),
                    stepGroups = listOf(StepGroup(null, listOf("Halve the aubergines and bake them.")))
                )
            )
        }
        compose.setContent {
            MigaTheme(darkTheme = false) {
                RecipeDetailPager(
                    recipeIds = listOf(recipeId),
                    initialRecipeId = recipeId,
                    viewModelFor = { id -> remember(id) { RecipeDetailViewModel(app.repository, id, app.settingsRepository) } },
                    onBack = {},
                    onEdit = {}
                )
            }
        }
        waitFor(if (tips.isEmpty()) "that may help you" else "from this recipe")
    }
}
