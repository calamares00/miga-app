package org.calamares.miga.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureScreenRoboImage
import kotlinx.coroutines.runBlocking
import org.calamares.miga.MigaApp
import org.calamares.miga.data.local.entity.RecipeBookEntity
import org.calamares.miga.data.model.Ingredient
import org.calamares.miga.data.model.IngredientGroup
import org.calamares.miga.data.model.StepGroup
import org.calamares.miga.data.model.emptyRecipeDraft
import org.calamares.miga.ui.books.RecipeBooksScreen
import org.calamares.miga.ui.books.RecipeBooksViewModel
import org.calamares.miga.ui.detail.RecipeDetailPager
import org.calamares.miga.ui.detail.RecipeDetailViewModel
import org.calamares.miga.ui.favorites.FavoritesTab
import org.calamares.miga.ui.favorites.FavoritesViewModel
import org.calamares.miga.ui.list.RecipeListScreen
import org.calamares.miga.ui.list.RecipeListViewModel
import org.calamares.miga.ui.list.TestMigaApp
import org.calamares.miga.ui.shoppinglist.ShoppingListScreen
import org.calamares.miga.ui.shoppinglist.ShoppingListViewModel
import org.calamares.miga.ui.theme.MigaTheme
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The main screens with the system font at its largest (200 %), to check nothing is cut or
 * overlaps. Off in normal runs; run with MIGA_LARGE_FONT_DIR set to write the pictures there.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = TestMigaApp::class, qualifiers = "es-rES-w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LargeFontShotsTest {

    @get:Rule
    val compose = createComposeRule()

    private val out: String? = System.getenv("MIGA_LARGE_FONT_DIR")
    private val app: MigaApp = ApplicationProvider.getApplicationContext()

    private fun large(content: @Composable () -> Unit) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                MigaTheme(darkTheme = false) { Surface(Modifier.fillMaxSize()) { content() } }
            }
        }
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        Thread.sleep(800)
        captureScreenRoboImage("$out/$name.png")
    }

    private fun book(): Long = runBlocking {
        val id = app.database.recipeBookDao().insert(RecipeBookEntity(uid = "book", name = "Recetas de la familia Martínez", coverPhotoUri = null, createdAt = 0L))
        app.repository.saveRecipe(
            emptyRecipeDraft(id).copy(
                name = "Ternera a la jardinera con guisantes y zanahorias",
                categoryName = "Guisos y potajes",
                servings = 4,
                prepTimeMinutes = 20,
                cookTimeMinutes = 90,
                ingredientGroups = listOf(IngredientGroup(null, listOf(
                    Ingredient("carne magra de ternera, en tacos", 1.0, "kg"),
                    Ingredient("caldo de verduras", 0.5, "l"),
                    Ingredient("cebolla, picada", 1.0, null),
                    Ingredient("guisantes", 150.0, "g")
                ))),
                stepGroups = listOf(StepGroup(null, listOf(
                    "Dora la carne en una cazuela con aceite a fuego fuerte, sin moverla al principio.",
                    "Añade la cebolla y deja que se poche 10 minutos a fuego medio."
                )))
            )
        )
        app.repository.saveRecipe(emptyRecipeDraft(id).copy(name = "Tortilla de patatas", categoryName = "Huevos"))
        id
    }

    @Test
    fun books() {
        assumeTrue(out != null)
        book()
        val viewModel = RecipeBooksViewModel(app.repository, app.settingsRepository)
        large { RecipeBooksScreen(viewModel = viewModel, onBookClick = {}, onAddBookClick = {}, onEditBookClick = {}) }
        shot("font200_books")
    }

    @Test
    fun recipes() {
        assumeTrue(out != null)
        val id = book()
        val viewModel = RecipeListViewModel(app.repository, id, app.settingsRepository)
        large {
            RecipeListScreen(
                viewModel = viewModel, onBack = {}, onRecipeClick = {}, onEditRecipeClick = {}, onAddRecipeClick = {},
                onAddRecipesFromPhotos = {}, onSearchDishClick = {}, onAddRecipeFromUrl = {}
            )
        }
        shot("font200_recipes")
    }

    @Test
    fun detail() {
        assumeTrue(out != null)
        book()
        val recipeId = runBlocking { app.repository.getAllRecipesOnce().first { it.name.startsWith("Ternera") }.id }
        large {
            RecipeDetailPager(
                recipeIds = listOf(recipeId),
                initialRecipeId = recipeId,
                viewModelFor = { id -> remember(id) { RecipeDetailViewModel(app.repository, id, app.settingsRepository) } },
                onBack = {},
                onEdit = {}
            )
        }
        shot("font200_detail")
    }

    @Test
    fun shopping() {
        assumeTrue(out != null)
        runBlocking {
            app.repository.shopping.addShoppingListEntries(listOf(
                Ingredient("Tomates", 2.0, "kg"), Ingredient("Leche semidesnatada sin lactosa", 6.0, "brik"),
                Ingredient("Anacardos", null, null), Ingredient("Papel de cocina", null, null), Ingredient("Turrón", null, null)
            ))
        }
        val viewModel = ShoppingListViewModel(app.repository, app.settingsRepository)
        large { ShoppingListScreen(viewModel) }
        shot("font200_shopping")
    }

    @Test
    fun favorites() {
        assumeTrue(out != null)
        val viewModel = FavoritesViewModel(app.repository)
        large { FavoritesTab(viewModel, recipes = {}, onRecipeClick = {}, onOpenSource = {}, onImport = { _, _ -> }, onOnlineRecipeClick = { _, _ -> }) }
        shot("font200_favorites")
    }
}
