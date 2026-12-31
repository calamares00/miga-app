package org.calamares.miga

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ComposeUIViewController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.savedstate.read
import kotlinx.coroutines.launch
import org.calamares.miga.data.model.toSummary
import org.calamares.miga.ui.books.RecipeBookCard
import org.calamares.miga.ui.components.RecipeCard
import org.calamares.miga.ui.detail.HealthState
import org.calamares.miga.ui.detail.NutritionState
import org.calamares.miga.ui.detail.RecipeDetailContent
import org.calamares.miga.ui.theme.MigaTheme
import platform.UIKit.UIViewController

/** Entry point from Swift (see iosApp/MigaApp.swift). */
@Suppress("FunctionName", "unused")
fun MainViewController(): UIViewController {
    L10n.source = AppLocale
    return ComposeUIViewController { MigaIosApp() }
}

/**
 * Books, recipes of a book and a recipe. The cards, the theme and the recipe page are the Android
 * app's; only the frame around them is written here, because Android's screens still need pieces
 * that are not ported (assistant, sharing, sync).
 */
@Composable
private fun MigaIosApp() {
    val library = remember { Library() }
    LaunchedEffect(library) { library.installBundledPacks() }
    MigaTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            val navigation = rememberNavController()
            val id = listOf(navArgument("id") { type = NavType.LongType })
            NavHost(navigation, startDestination = "books") {
                composable("books") { BooksScreen(library) { navigation.navigate("book/$it") } }
                composable("book/{id}", id) { entry ->
                    BookScreen(library, entry.arguments!!.read { getLong("id") }, { navigation.popBackStack() }) { navigation.navigate("recipe/$it") }
                }
                composable("recipe/{id}", id) { entry ->
                    RecipeScreen(library, entry.arguments!!.read { getLong("id") }) { navigation.popBackStack() }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BooksScreen(library: Library, onOpen: (Long) -> Unit) {
    val books by remember { library.books() }.collectAsStateWithLifecycle(emptyList())
    Scaffold(topBar = { Bar(L10n.str(R.string.my_books)) }) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(padding).fillMaxSize()
        ) {
            items(books, key = { it.id }) { book ->
                RecipeBookCard(book, selectionMode = false, isSelected = false, onClick = { onOpen(book.id) }, onLongClick = {})
            }
        }
    }
}

@Composable
private fun BookScreen(library: Library, bookId: Long, onBack: () -> Unit, onOpen: (Long) -> Unit) {
    val recipes by remember(bookId) { library.recipes(bookId) }.collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    Scaffold(topBar = { Bar(recipes.firstOrNull()?.recipeBookName.orEmpty(), onBack) }) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(padding).fillMaxSize()
        ) {
            items(recipes, key = { it.id }) { recipe ->
                RecipeCard(
                    recipe = recipe.toSummary(),
                    compact = false,
                    selectionMode = false,
                    isSelected = false,
                    onClick = { onOpen(recipe.id) },
                    onLongClick = {},
                    onToggleFavorite = { scope.launch { library.setFavorite(recipe.id, !recipe.isFavorite) } }
                )
            }
        }
    }
}

@Composable
private fun RecipeScreen(library: Library, recipeId: Long, onBack: () -> Unit) {
    val recipe by remember(recipeId) { library.recipe(recipeId) }.collectAsStateWithLifecycle(null)
    val scope = rememberCoroutineScope()
    val current = recipe ?: return
    Box {
        RecipeDetailContent(
            recipe = current,
            scrollState = rememberScrollState(),
            healthState = if (current.healthRating == null) HealthState.Idle else HealthState.Loaded,
            onRetryHealth = {},
            nutritionState = if (current.nutritionInfo == null) NutritionState.Idle else NutritionState.Loaded,
            onRetryNutrition = {},
            carbPortionGrams = null,
            onRecalculateAnalysis = null,
            onSubstituteIngredient = null,
            onRatingChange = { scope.launch { library.setRating(recipeId, it) } },
            onAddToShoppingList = {},
            onPhotoClick = {},
            tipCount = 0,
            ownTips = false,
            onShowTips = {},
            journalActions = null
        )
        IconButton(
            onClick = onBack,
            colors = IconButtonDefaults.iconButtonColors(containerColor = Color.Black.copy(alpha = 0.35f), contentColor = Color.White),
            modifier = Modifier.statusBarsPadding().padding(8.dp)
        ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = L10n.str(R.string.back)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Bar(title: String, onBack: (() -> Unit)? = null) {
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = L10n.str(R.string.back)) }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
    )
}
