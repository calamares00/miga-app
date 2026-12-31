package org.calamares.miga.ui

import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollToNodeAction
import kotlinx.coroutines.flow.first
import org.calamares.miga.AppLocale
import org.calamares.miga.TextId
import org.calamares.miga.bestEffort
import org.calamares.miga.data.model.displayCategoryName
import org.calamares.miga.data.model.ShoppingGrouping
import org.calamares.miga.data.model.ColorTheme
import org.calamares.miga.ui.theme.lightColorSchemeFor
import org.calamares.miga.widget.WidgetLines
import org.calamares.miga.widget.WidgetStyle
import org.calamares.miga.widget.WidgetSettingsScreen
import org.calamares.miga.data.backup.BackupFrequency
import org.calamares.miga.data.backup.AutoBackupConfig
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import android.content.Intent
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.printToString
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureScreenRoboImage
import kotlinx.coroutines.runBlocking
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.data.model.Ingredient
import org.calamares.miga.MigaApp
import org.calamares.miga.data.ai.AiProvider
import org.calamares.miga.data.allergens.Allergen
import org.calamares.miga.data.export.RecipeExporter
import org.calamares.miga.data.health.AllergenDisplay
import org.calamares.miga.data.health.HealthPrefs
import org.calamares.miga.data.health.PortionPlan
import org.calamares.miga.data.local.entity.RecipeBookEntity
import org.calamares.miga.data.repository.copyRecipeToBook
import org.calamares.miga.data.share.RecipeLinkIntents
import org.calamares.miga.ui.list.TestMigaApp
import org.calamares.miga.ui.navigation.MigaNavHost
import org.calamares.miga.ui.theme.MigaTheme
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Screenshots of the real app for the website and the store listing: the app's navigation (what
 * MainActivity shows once the welcome has been seen) with recipe packs from miga-packs installed
 * as the app installs them, driven through its interface like a user would. Off in normal runs;
 * run recordRoborazziDebug with MIGA_SHOTS_DIR (output folder) and MIGA_PACKS_DIST
 * (miga-packs/dist) set.
 */
abstract class StoreShotsTest(
    /** Packs to install, the first one being where the family book's recipes come from. */
    private val packs: List<String>,
    private val familyBook: String,
    /** Recipes copied to the family book: the first one is its cover and is opened. */
    private val familyRecipes: List<String>,
    private val healthRecipe: String,
    private val darkRecipe: String,
    private val shopping: List<Triple<String, Double?, String?>>
) {

    @get:Rule
    val compose = createComposeRule()

    private val app: MigaApp = ApplicationProvider.getApplicationContext()
    private val out: String? = System.getenv("MIGA_SHOTS_DIR")
    private val dist: String? = System.getenv("MIGA_PACKS_DIST")

    /** Installs a pack ZIP with the version in its file name, so the catalogue offers no update. */
    private fun installPack(id: String): Long = runBlocking {
        val zip = File(dist!!).listFiles()!!.filter { it.name.startsWith("$id-v") }.maxBy { it.name }
        val version = zip.name.removePrefix("$id-v").removeSuffix(".zip").toInt()
        RecipeExporter.importPackFromBytes(app, zip.readBytes(), app.repository, id, version, null)
        app.repository.books.findRecipeBookByPackId(id)!!.id
    }

    private fun recipeIn(bookId: Long, name: String) = runBlocking {
        app.repository.getRecipesForBookOnce(bookId).first { it.name == name }
    }

    private fun log(message: String) = File(out!!, "progress.log").appendText("${System.currentTimeMillis() / 1000} $message\n")

    private fun waitFor(text: String, substring: Boolean = true) {
        runCatching {
            compose.waitUntil(45_000) { compose.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty() }
        }.onFailure {
            log("not found: $text")
            captureScreenRoboImage("$out/fail.png")
            throw it
        }
    }

    private fun tap(text: String, substring: Boolean = true) {
        log("tap $text")
        waitFor(text, substring)
        // Pagers keep the neighbouring pages composed off screen (the books filters): tap the
        // copy that is on screen.
        val width = compose.onAllNodes(androidx.compose.ui.test.isRoot())[0].fetchSemanticsNode().boundsInRoot.right
        val nodes = compose.onAllNodesWithText(text, substring = substring)
        val visible = nodes.fetchSemanticsNodes().indexOfFirst { it.boundsInRoot.left >= 0f && it.boundsInRoot.left < width }
        nodes[if (visible >= 0) visible else 0].performClick()
        settle()
    }

    /** A row of a lazy list (a book's recipes), scrolled into view first: off screen it is not composed. */
    private fun reveal(text: String) {
        bestEffort { compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(text)) }
        settle()
        waitFor(text)
    }

    /** By its label or, when it only shows an icon, by its description. */
    private fun tapIcon(description: String) {
        log("tap icon $description")
        val matcher = hasContentDescription(description).or(hasText(description))
        runCatching { compose.waitUntil(15_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() } }.onFailure {
            val roots = compose.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes()
            log("not found: $description; roots ${roots.size}")
            roots.indices.forEach { index ->
                log(compose.onAllNodes(androidx.compose.ui.test.isRoot())[index].printToString())
            }
            throw it
        }
        compose.onAllNodes(matcher).onFirst().performClick()
        settle()
    }

    /** The floating button at the bottom right (its label is not in the semantics tree). */
    private fun tapFab() {
        log("tap fab")
        val root = compose.onAllNodes(androidx.compose.ui.test.isRoot())[0]
        val bounds = root.fetchSemanticsNode().boundsInRoot
        root.performTouchInput { click(androidx.compose.ui.geometry.Offset(bounds.right * 0.8f, bounds.bottom * 0.95f)) }
        settle()
    }

    private fun scrollTo(text: String) {
        waitFor(text)
        compose.onAllNodesWithText(text, substring = true).onFirst().performScrollTo()
        settle()
    }

    private fun back() {
        log("back")
        Espresso.pressBack()
        settle()
    }

    /** Lets animations and photos finish before a shot. */
    private fun settle() {
        compose.waitForIdle()
        Thread.sleep(1200)
        compose.waitForIdle()
    }

    private fun shot(name: String) {
        log("shot $name")
        settle()
        captureScreenRoboImage("$out/$name.png")
    }

    private var dark by mutableStateOf(false)


    private fun prepareLibrary() = runBlocking {
        // The default categories, utensils and products are set up when the app starts.
        val start = System.currentTimeMillis()
        while (!app.settingsRepository.areDefaultsSetUp() && System.currentTimeMillis() - start < 30_000) Thread.sleep(200)
        // The settings outlive a test in the same process while the database does not: after
        // another test the defaults count as set up in an empty database. Set them up again.
        if (app.database.ingredientCategoryDao().observeAll().first().isEmpty()) {
            val language = if (AppLocale.locale().language == "es") "es" else "en"
            app.repository.seedDefaultUtensils(language)
            app.repository.seedDefaultCategories(language)
            app.repository.seedIngredientCatalogDefaults(language)
        }
        app.settingsRepository.setOnboardingDone()
        // The assistant ready (a key is enough to show its options; nothing is sent), but no
        // automatic health or nutrition check, which would call it on every recipe.
        app.settingsRepository.setAiHealthEnabled(false)
        app.settingsRepository.setAiNutritionEnabled(false)
        app.settingsRepository.setApiKey(AiProvider.GEMINI, "shots-key-not-used")
        val source = installPack(packs.first())
        packs.drop(1).forEach {
            installPack(it)
            log("installed $it")
        }
        // A book of one's own, as a family would start it: a few recipes copied from the packs.
        val family = app.database.recipeBookDao().insert(
            RecipeBookEntity(uid = "abuela", name = familyBook, coverPhotoUri = null, createdAt = System.currentTimeMillis())
        )
        familyRecipes.forEach { app.repository.copyRecipeToBook(app, recipeIn(source, it), family) }
        val cover = app.repository.getRecipesForBookOnce(family).first { it.name == familyRecipes.first() }.coverPhotoUri
        val dao = app.database.recipeBookDao()
        dao.update(dao.findByUid("abuela")!!.copy(coverPhotoUri = cover))
        dao.setPinned(family, true)
        log("library ready")
    }

    private fun str(id: TextId) = L10n.str(id)

    private companion object {
        const val INSTAGRAM_LINK = "https://www.instagram.com/reel/DMigaRecetas/"
        const val BACKUP_FOLDER = "content://com.android.externalstorage.documents/tree/primary%3ADownload%2FMiga"
    }

    /**
     * The list widget's settings with its preview, drawn from the same shopping list (the widget
     * itself lives on the home screen, out of reach of these tests).
     */
    @Test
    fun widget() {
        assumeTrue(out != null && dist != null)
        prepareLibrary()
        val groups = runBlocking {
            app.repository.shopping.addIngredientsToShoppingList(shopping.map { (name, quantity, unit) -> Ingredient(name, quantity, unit) })
            app.repository.shopping.observeShoppingList().first().also { list ->
                list.flatMap { it.items }.takeLast(2).forEach { app.repository.shopping.setShoppingListItemChecked(it.id, true) }
            }
            app.repository.shopping.observeShoppingList().first()
        }
        val lists = runBlocking { app.repository.shopping.observeShoppingLists().first() }
        val style = WidgetStyle(opacity = 90)
        compose.setContent {
            MigaTheme(darkTheme = false) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    WidgetSettingsScreen(
                        style = style,
                        lists = lists,
                        previewTitle = lists.first().name.let { if (it.isBlank()) str(R.string.shopping) else it },
                        shared = false,
                        previewScheme = lightColorSchemeFor(ColorTheme.DEFAULT),
                        previewLines = WidgetLines.build(
                            groups, ShoppingGrouping.CATEGORIES, emptyList(), emptySet(), style,
                            missingTitle = str(R.string.not_available),
                            trolleyTitle = str(R.string.trolley),
                            categoryTitle = ::displayCategoryName
                        ),
                        onChange = {},
                        onDone = {}
                    )
                }
            }
        }
        shot("18_widget")
    }

    @Test
    fun tour() {
        assumeTrue(out != null && dist != null)
        prepareLibrary()
        compose.setContent {
            MigaTheme(darkTheme = dark) { Surface(modifier = Modifier.fillMaxSize()) { MigaNavHost() } }
        }
        waitFor(familyBook)
        shot("01_books")

        tap(familyBook)
        waitFor(familyBook)
        shot("02_book")
        reveal(familyRecipes.first())

        tap(familyRecipes.first())
        waitFor(str(R.string.ingredients))
        shot("03_recipe")
        scrollTo(str(R.string.method))
        shot("04_recipe_steps")

        tapIcon(str(R.string.cooking_mode))
        shot("05_cook_mode")
        back()
        back()
        back()

        // A weekly shop, written as people write it, sorted by the supermarket's aisles.
        runBlocking {
            app.repository.shopping.addIngredientsToShoppingList(shopping.map { (name, quantity, unit) -> Ingredient(name, quantity, unit) })
        }
        // The list is sorted by aisle once the ingredient catalogue has been read.
        val sortedBy = System.currentTimeMillis() + 45_000
        while (runBlocking { app.repository.shopping.observeShoppingList().first().size } <= 1 && System.currentTimeMillis() < sortedBy) Thread.sleep(200)
        log("aisles " + runBlocking { app.repository.shopping.observeShoppingList().first().map { it.categoryName } })
        tap(str(R.string.shopping), substring = false)
        shot("06_shopping")
        // At the shop: big rows in aisle order, with a few things already in the trolley.
        runBlocking {
            app.repository.shopping.observeShoppingList().first().flatMap { it.items }.take(3)
                .forEach { app.repository.shopping.setShoppingListItemChecked(it.id, true) }
        }
        tap(str(R.string.at_the_shop), substring = false)
        shot("17_shopping_shop")
        tap(str(R.string.list_mode), substring = false)

        tap(str(R.string.search), substring = false)
        shot("07_search")
        tapIcon(str(R.string.filters))
        tap(str(R.string.filter_coeliac))
        tap(Allergen.EGGS.label, substring = false)
        shot("08_filters")
        back()

        // Health: only my allergens, coeliacs, carbohydrate portions and a plan.
        runBlocking {
            app.settingsRepository.setHealthPrefs(
                HealthPrefs(allergenDisplay = AllergenDisplay.MINE, myAllergens = setOf(Allergen.EGGS, Allergen.MILK), coeliac = true)
            )
            app.settingsRepository.setCarbCountingEnabled(true)
            app.settingsRepository.setPortionPlan(PortionPlan.EXAMPLE_1500)
        }
        tap(str(R.string.settings), substring = false)
        tap(str(R.string.settings_health), substring = false)
        shot("09_health_settings")
        back()

        // Automatic backup: weekly into a folder, the last one a few hours ago.
        runBlocking {
            app.settingsRepository.setAutoBackupConfig(
                AutoBackupConfig(enabled = true, frequency = BackupFrequency.WEEKLY, folderUri = BACKUP_FOLDER)
            )
            app.settingsRepository.recordAutoBackupSuccess("miga-auto.zip", System.currentTimeMillis() - 3 * 3_600_000L)
        }
        scrollTo(str(R.string.backup))
        tap(str(R.string.backup), substring = false)
        scrollTo(str(R.string.auto_backup_now))
        shot("19_backup")
        back()

        tap(str(R.string.books), substring = false)
        tap(familyBook)
        reveal(healthRecipe)
        tap(healthRecipe)
        waitFor(str(R.string.carb_title))
        shot("10_recipe_health")
        tap(str(R.string.plan_fit_action))
        shot("11_fit_meal")
        back()
        back()
        tapFab()
        shot("12_new_recipe")
        back()

        // A reel shared from Instagram to Miga asks which book to import it into.
        RecipeLinkIntents.handle(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, INSTAGRAM_LINK))
        waitFor(str(R.string.shared_link_title_instagram))
        shot("16_share_instagram")
        tap(str(R.string.cancel), substring = false)
        back()
        tapIcon(str(R.string.ideas))
        shot("14_ideas")
        back()
        tap(str(R.string.books), substring = false)
        tap(familyBook)

        dark = true
        reveal(darkRecipe)
        tap(darkRecipe)
        shot("13_recipe_dark")
        log("done")
    }
}

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = TestMigaApp::class, qualifiers = "es-rES-w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StoreShotsEsTest : StoreShotsTest(
    packs = listOf("cocina-espanola", "tapas-espanolas", "arroces", "cocina-italiana", "panaderia", "saludable-vegetariano"),
    familyBook = "Recetas de la abuela",
    familyRecipes = listOf("Pollo al ajillo", "Cocido madrileño", "Lentejas estofadas con chorizo", "Fabada asturiana", "Torrijas", "Arroz con leche", "Tarta de Santiago"),
    healthRecipe = "Lentejas estofadas con chorizo",
    darkRecipe = "Tarta de Santiago",
    shopping = listOf(
        Triple("tomates", 1.0, "kg"), Triple("plátanos", 6.0, null), Triple("limones", 3.0, null), Triple("lechuga", 1.0, null),
        Triple("cebollas", 2.0, null), Triple("merluza", 600.0, "g"), Triple("carne picada de ternera", 500.0, "g"),
        Triple("leche", 2.0, "l"), Triple("yogures naturales", 4.0, null), Triple("huevos", 12.0, null), Triple("arroz", 1.0, "kg"),
        Triple("lentejas pardinas", 500.0, "g"), Triple("aceite de oliva virgen extra", 1.0, "l"), Triple("café", 1.0, "paquete")
    )
)

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = TestMigaApp::class, qualifiers = "en-rGB-w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StoreShotsEnTest : StoreShotsTest(
    packs = listOf("spanish-cooking", "spanish-tapas", "rice-dishes", "italian-cooking", "bakery", "healthy-vegetarian"),
    familyBook = "Grandma's recipes",
    familyRecipes = listOf("Garlic chicken", "Cocido madrileño", "Lentil stew with chorizo", "Fabada asturiana", "Torrijas", "Rice pudding", "Santiago almond cake"),
    healthRecipe = "Lentil stew with chorizo",
    darkRecipe = "Santiago almond cake",
    shopping = listOf(
        Triple("tomatoes", 1.0, "kg"), Triple("bananas", 6.0, null), Triple("lemons", 3.0, null), Triple("lettuce", 1.0, null),
        Triple("onions", 2.0, null), Triple("hake", 600.0, "g"), Triple("minced beef", 500.0, "g"),
        Triple("milk", 2.0, "l"), Triple("natural yoghurts", 4.0, null), Triple("eggs", 12.0, null), Triple("rice", 1.0, "kg"),
        Triple("brown lentils", 500.0, "g"), Triple("extra virgin olive oil", 1.0, "l"), Triple("coffee", 1.0, "packet")
    )
)
