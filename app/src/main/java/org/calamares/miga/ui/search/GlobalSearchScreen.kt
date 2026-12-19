package org.calamares.miga.ui.search

import org.calamares.miga.ui.components.AllergenWarning
import kotlinx.coroutines.launch
import org.calamares.miga.ui.components.keepScrollInSheet
import org.calamares.miga.data.model.SavedFilter
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.filled.AutoAwesome
import org.calamares.miga.ui.components.AdaptiveScaffold
import org.calamares.miga.ui.components.rememberAiReady
import org.calamares.miga.ui.components.ResultsHeader
import org.calamares.miga.ui.components.ActiveFilterChips
import org.calamares.miga.ui.theme.recipePhotoFrame
import org.calamares.miga.L10n
import org.calamares.miga.R
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.OutlinedButton
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.FavoriteBorder
import org.calamares.miga.ui.components.EmptyState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import androidx.compose.ui.platform.LocalContext
import coil3.request.ImageRequest
import coil3.network.httpHeaders
import coil3.network.NetworkHeaders
import org.calamares.miga.ui.components.FilterSheetContent

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlobalSearchScreen(
    viewModel: GlobalSearchViewModel,
    onRecipeClick: (Long) -> Unit,
    title: String = L10n.str(R.string.search_recipes_2),
    /** The Favourites tab: only favourites, so that condition is implicit and not offered. */
    favoritesOnly: Boolean = false,
    /** Shows a back arrow: the screen was opened on top of another one (from the statistics). */
    onBack: (() -> Unit)? = null,
    /** Improve the selected recipes with AI, all together (see BulkPolishScreen). */
    onPolishRecipes: ((List<Long>) -> Unit)? = null,
    /**
     * Inside the Favourites tab, under its title and section chips: no title bar of its own, only
     * the selection bar while recipes are being chosen.
     */
    embedded: Boolean = false,
    /** Opens a recipe of an online book found on the server (search tab only). */
    onOnlineRecipeClick: ((bookId: Long, uid: String) -> Unit)? = null
) {
    val aiEnabled = rememberAiReady()
    val onlineHits by viewModel.onlineHits.collectAsStateWithLifecycle()
    val shownOnlineHits = if (onOnlineRecipeClick != null) onlineHits else emptyList()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val selectedIds by viewModel.selectedIds.collectAsStateWithLifecycle()
    val selectionMode = selectedIds.isNotEmpty()
    var showFilters by remember { mutableStateOf(false) }
    /** The search tab (not Favourites nor a list opened from the statistics) also offers recent and saved searches and "What can I cook?". */
    val searchTab = !favoritesOnly && onBack == null
    val recentSearches by viewModel.recentSearches.collectAsStateWithLifecycle()
    val savedFilters by viewModel.savedFilters.collectAsStateWithLifecycle()
    val pantryMode by viewModel.pantryMode.collectAsStateWithLifecycle()
    val pantryItems by viewModel.pantryItems.collectAsStateWithLifecycle()
    val pantryMatches by viewModel.pantryMatches.collectAsStateWithLifecycle()
    var showSaveSearch by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val openRecipe: (Long) -> Unit = { id -> viewModel.rememberQuery(); onRecipeClick(id) }
    BackHandler(enabled = pantryMode) { viewModel.setPantryMode(false) }
    var deletingSaved by remember { mutableStateOf<SavedFilter?>(null) }
    val sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
    val filterScope = rememberCoroutineScope()

    /** In Favourites, "only favourites" is implicit and does not count as an applied filter. */
    val activeCount = filter.activeConditions(ignoreFavorites = favoritesOnly)
    val filtersApplied = activeCount > 0
    /** Nothing typed or filtered yet on the search tab: offer "What can I cook?" and the recent and saved searches. */
    val showStart = searchTab && filter.query.isBlank() && !filtersApplied && !selectionMode
    val startItems: LazyListScope.() -> Unit = {
        searchStartItems(
            recent = recentSearches,
            saved = savedFilters,
            onPantry = { viewModel.setPantryMode(true) },
            onRecent = viewModel::updateQuery,
            onClearRecent = viewModel::clearRecentSearches,
            onSaved = viewModel::applySavedFilter,
            onDeleteSaved = { deletingSaved = it }
        )
    }

    AdaptiveScaffold(
        contentWindowInsets = if (embedded) WindowInsets(0) else WindowInsets.safeDrawing.exclude(WindowInsets.navigationBars).exclude(WindowInsets.ime),
        topBar = {
            if (selectionMode) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    title = { Text(L10n.plural(R.plurals.n_selected, selectedIds.size)) },
                    navigationIcon = {
                        IconButton(onClick = viewModel::clearSelection) {
                            Icon(Icons.Filled.Close, contentDescription = L10n.str(R.string.cancel_selection))
                        }
                    },
                    actions = {
                        if (aiEnabled && onPolishRecipes != null) {
                            IconButton(onClick = {
                                onPolishRecipes(selectedIds.toList())
                                viewModel.clearSelection()
                            }) {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = L10n.str(R.string.bulk_polish_action))
                            }
                        }
                        IconButton(onClick = { viewModel.addSelectedToShoppingList() }) {
                            Icon(Icons.Filled.ShoppingCart, contentDescription = L10n.str(R.string.add_shopping_list))
                        }
                    }
                )
            } else if (!embedded) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    title = { Text(if (pantryMode) L10n.str(R.string.pantry_title) else title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        if (pantryMode) {
                            IconButton(onClick = { viewModel.setPantryMode(false) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = L10n.str(R.string.back)) }
                        } else if (onBack != null) {
                            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = L10n.str(R.string.back)) }
                        }
                    },
                )
            }
        }
    ) { padding ->
        if (pantryMode) {
            PantryContent(
                items = pantryItems,
                matches = pantryMatches,
                onAdd = viewModel::addPantryItems,
                onRemove = viewModel::removePantryItem,
                onClear = viewModel::clearPantry,
                onRecipeClick = onRecipeClick,
                modifier = Modifier.fillMaxSize().padding(padding)
            )
            return@AdaptiveScaffold
        }
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            // The same header on Search and Favourites: the search field with the filters next to
            // it, the filters applied as chips and, over the results, how many and their order.
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = filter.query,
                    onValueChange = viewModel::updateQuery,
                    modifier = Modifier.weight(1f),
                    placeholder = {
                        Text(
                            L10n.str(if (favoritesOnly) R.string.search_in_favourites else R.string.name_ingredient_tag),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (filter.query.isNotEmpty()) {
                            IconButton(onClick = { viewModel.updateQuery("") }) {
                                Icon(Icons.Filled.Close, contentDescription = L10n.str(R.string.close_search))
                            }
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { viewModel.rememberQuery(); keyboard?.hide() })
                )
                if (searchTab && (filtersApplied || filter.query.isNotBlank())) {
                    IconButton(onClick = { showSaveSearch = true }) {
                        Icon(Icons.Filled.BookmarkAdd, contentDescription = L10n.str(R.string.save_search))
                    }
                }
                IconButton(onClick = { showFilters = true }) {
                    BadgedBox(badge = { if (filtersApplied) Badge { Text(activeCount.toString()) } }) {
                        Icon(Icons.Filled.FilterList, contentDescription = L10n.str(R.string.filters))
                    }
                }
            }

            ActiveFilterChips(
                filter = filter,
                onChange = viewModel::applyFilter,
                onClearAll = { viewModel.clearFilters() },
                ignoreFavorites = favoritesOnly
            )

            if (!uiState.isLoading && uiState.results.isNotEmpty()) {
                ResultsHeader(
                    count = uiState.results.size,
                    sort = filter.sortOption,
                    onSort = { viewModel.applyFilter(filter.copy(sortOption = it)) }
                )
            }

            when {
                uiState.isLoading -> Box(modifier = Modifier.fillMaxSize().weight(1f), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                uiState.results.isEmpty() && shownOnlineHits.isEmpty() -> when {
                    favoritesOnly && !filtersApplied && filter.query.isBlank() -> EmptyState(
                        icon = Icons.Filled.FavoriteBorder,
                        title = L10n.str(R.string.no_favourites_yet),
                        body = L10n.str(R.string.tap_heart_recipe_keep_handy),
                        modifier = Modifier.fillMaxSize().weight(1f)
                    )
                    showStart -> LazyColumn(
                        modifier = Modifier.fillMaxSize().weight(1f),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) { startItems() }
                    filter.query.isBlank() && !filter.isActive -> EmptyState(
                        icon = Icons.Filled.Search,
                        title = L10n.str(R.string.search_recipes),
                        body = L10n.str(R.string.name_ingredient_tag_utensil_difficulty),
                        modifier = Modifier.fillMaxSize().weight(1f)
                    )
                    else -> EmptyState(
                        icon = Icons.Filled.SearchOff,
                        title = L10n.str(R.string.no_results),
                        body = L10n.str(R.string.try_other_words_remove_filter),
                        modifier = Modifier.fillMaxSize().weight(1f)
                    ) {
                        if (filtersApplied) OutlinedButton(onClick = { viewModel.clearFilters() }) { Text(L10n.str(R.string.clear_filters)) }
                    }
                }
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize().weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (showStart) startItems()
                    items(uiState.results, key = { it.recipeId }) { result ->
                        SearchResultCard(
                            result = result,
                            selectionMode = selectionMode,
                            isSelected = result.recipeId in selectedIds,
                            onClick = {
                                if (selectionMode) viewModel.toggleSelection(result.recipeId) else openRecipe(result.recipeId)
                            },
                            onLongClick = { viewModel.startSelection(result.recipeId) }
                        )
                    }
                    // Found in online books, on the server: opened from there, never selected.
                    if (shownOnlineHits.isNotEmpty() && !selectionMode) {
                        item(key = "online_header") {
                            Text(
                                L10n.str(R.string.online_search_header),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
                            )
                        }
                        items(shownOnlineHits, key = { "online_${it.uid}" }) { hit ->
                            val context = LocalContext.current
                            val model = remember(hit.photoUrl) {
                                hit.photoUrl?.let { url ->
                                    ImageRequest.Builder(context).data(url)
                                        .httpHeaders(NetworkHeaders.Builder().apply { hit.photoHeaders.forEach { (key, value) -> set(key, value) } }.build())
                                        .build()
                                }
                            }
                            SearchResultCard(
                                result = hit.result,
                                selectionMode = false,
                                isSelected = false,
                                onClick = { viewModel.rememberQuery(); onOnlineRecipeClick?.invoke(hit.bookId, hit.uid) },
                                onLongClick = {},
                                photoModel = model
                            )
                        }
                    }
                }
            }
        }
    }

    deletingSaved?.let { saved ->
        DeleteSavedSearchDialog(
            filter = saved,
            onDelete = { viewModel.deleteSavedFilter(saved); deletingSaved = null },
            onDismiss = { deletingSaved = null }
        )
    }

    if (showSaveSearch) {
        SaveSearchDialog(
            onSave = { name -> viewModel.saveCurrentFilter(name); showSaveSearch = false },
            onDismiss = { showSaveSearch = false }
        )
    }

    if (showFilters) {
        ModalBottomSheet(onDismissRequest = { showFilters = false }, sheetState = sheetState) {
            Column(modifier = Modifier.keepScrollInSheet()) {
                FilterSheetContent(
                    filter = filter,
                    availableCategories = uiState.availableCategories,
                    availableTags = uiState.availableTags,
                    availableUtensils = uiState.availableUtensils,
                    availableIngredients = uiState.availableIngredients,
                    availableOrigins = uiState.availableOrigins,
                    onApply = { newFilter -> viewModel.applyFilter(newFilter) },
                    onClear = { viewModel.clearFilters() },
                    showFavoritesToggle = !favoritesOnly,
                    resultCount = uiState.results.size,
                    onShowResults = {
                        filterScope.launch { sheetState.hide() }.invokeOnCompletion { showFilters = false }
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SearchResultCard(
    result: SearchResult,
    selectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    /** What to load instead of [SearchResult.photoUri] (an online recipe's request). */
    photoModel: Any? = null
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = LocalIndication.current,
                onClick = onClick,
                onLongClick = onLongClick
            ),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (selectionMode) {
                Icon(
                    imageVector = if (isSelected) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                    contentDescription = if (isSelected) L10n.str(R.string.item_selected) else L10n.str(R.string.item_not_selected),
                    tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    if (result.photoUri != null) {
                        AsyncImage(
                            model = photoModel ?: result.photoUri,
                            contentDescription = result.recipeName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().recipePhotoFrame()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Restaurant,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxSize().padding(16.dp)
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = result.recipeName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.MenuBook,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = result.bookName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                Text(
                    text = result.difficultyLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AllergenWarning(result.warnAllergens)
            }
        }
    }
}
