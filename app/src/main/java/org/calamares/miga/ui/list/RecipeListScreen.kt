package org.calamares.miga.ui.list

import androidx.compose.foundation.layout.size

import org.calamares.miga.ui.components.ReadOnlyNotice

import androidx.compose.material.icons.filled.Lock

import org.calamares.miga.bestEffort
import org.calamares.miga.ui.components.keepScrollInSheet
import org.calamares.miga.ui.books.BookAbout
import org.calamares.miga.ui.components.ButtonContent
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Button
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import org.calamares.miga.ui.components.EmptyState
import org.calamares.miga.ui.components.UndoDeletionSnackbar
import org.calamares.miga.ui.components.rememberCameraCapture
import org.calamares.miga.ui.components.ShareSheet
import org.calamares.miga.data.export.ShareAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.toArgb
import org.calamares.miga.ui.components.AdaptiveScaffold
import org.calamares.miga.ui.components.GRID_CONTENT_WIDTH
import org.calamares.miga.ui.components.ResultsHeader
import org.calamares.miga.ui.components.ActiveFilterChips
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.filled.Edit
import org.calamares.miga.data.model.displayCategoryName
import org.calamares.miga.L10n
import org.calamares.miga.R
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.ViewHeadline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.filled.Category
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.calamares.miga.data.model.RecipeListViewMode
import org.calamares.miga.ui.common.BACKUP_MIME_TYPES
import org.calamares.miga.ui.components.FilterSheetContent
import org.calamares.miga.ui.components.ImportRecipesDialog
import org.calamares.miga.ui.components.NewRecipeSourceSheet
import org.calamares.miga.ui.components.rememberAiReady
import org.calamares.miga.ui.components.PhotoSourceSheet
import org.calamares.miga.ui.components.RecipeCard
import org.calamares.miga.ui.components.RecipeGridCard
import kotlinx.coroutines.launch

/** Most photos one import takes (pages of one recipe or several recipes). */
private const val MAX_IMPORT_PHOTOS = 20

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeListScreen(
    viewModel: RecipeListViewModel,
    onBack: () -> Unit,
    onRecipeClick: (Long) -> Unit,
    onEditRecipeClick: (Long) -> Unit,
    onAddRecipeClick: () -> Unit,
    /** Photos taken or picked to read recipes from: one recipe or several, sorted out by the AI. */
    onAddRecipesFromPhotos: (List<String>) -> Unit,
    onSearchDishClick: () -> Unit,
    onAddRecipeFromUrl: (String) -> Unit,
    /** Improve the selected recipes with AI, all together (see BulkPolishScreen). */
    onPolishRecipes: (List<Long>) -> Unit = {},
    onEditBookClick: () -> Unit = {}
) {
    val aiEnabled = rememberAiReady()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val viewMode by viewModel.viewMode.collectAsStateWithLifecycle()
    val collapsedCategories by viewModel.collapsedCategories.collectAsStateWithLifecycle()
    // While searching or filtering every category is shown open, so no result is hidden.
    val collapsingEnabled = filter.query.isBlank() && !filter.isActive
    val selectedIds by viewModel.selectedIds.collectAsStateWithLifecycle()
    val selectionMode = selectedIds.isNotEmpty()
    var showFilters by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showViewModeMenu by remember { mutableStateOf(false) }
    var showDeleteSelectedConfirm by remember { mutableStateOf(false) }
    /** "Share" asked for the selected recipes (true) or the whole book (false); null when not asked. */
    var shareSelectionOnly by remember { mutableStateOf<Boolean?>(null) }
    val pendingCollection by viewModel.pendingCollection.collectAsStateWithLifecycle()
    // The search field and filters show only when asked for with the search icon (or while a
    // search or filter is applied), so the book opens straight onto its recipes.
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    val searchVisible = searchOpen || filter.query.isNotBlank() || filter.isActive
    val searchFocus = remember { FocusRequester() }
    fun closeSearch() {
        viewModel.updateQuery("")
        viewModel.clearFilters()
        searchOpen = false
    }
    BackHandler(enabled = searchVisible && !selectionMode) { closeSearch() }
    BackHandler(enabled = selectionMode) { viewModel.clearSelection() }
    val targetBooks by viewModel.targetBooks.collectAsStateWithLifecycle()
    var showBulkEditSheet by remember { mutableStateOf(false) }
    var showPhotoSourceSheet by remember { mutableStateOf(false) }
    var showNewRecipeSheet by remember { mutableStateOf(false) }
    var showUrlImportDialog by remember { mutableStateOf(false) }
    val capturedPageUris = remember { mutableStateListOf<String>() }
    var showAddAnotherPageDialog by remember { mutableStateOf(false) }
    val sheetState = rememberBottomSheetState(SheetValue.Hidden)
    val photoSheetState = rememberBottomSheetState(SheetValue.Hidden)
    val newRecipeSheetState = rememberBottomSheetState(SheetValue.Hidden)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    UndoDeletionSnackbar(snackbarHostState)

    val importRecipeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.importRecipeFile(context, uri) { message ->
                scope.launch { snackbarHostState.showSnackbar(message) }
            }
        }
    }
    val cameraCapture = rememberCameraCapture { path -> capturedPageUris.add(path); showAddAnotherPageDialog = true }
    val galleryPickerForPhotoImport = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = MAX_IMPORT_PHOTOS)
    ) { uris -> if (uris.isNotEmpty()) onAddRecipesFromPhotos(uris.map { it.toString() }) }

    AdaptiveScaffold(
        maxContentWidth = GRID_CONTENT_WIDTH,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (selectionMode) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    title = { Text(selectedRecipesText(selectedIds.size), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        IconButton(onClick = viewModel::clearSelection) {
                            Icon(Icons.Filled.Close, contentDescription = L10n.str(R.string.cancel_selection))
                        }
                    },
                    // The same bar as for books: edit (one), share, delete, and the rest under "More".
                    actions = {
                        if (!uiState.isLockedBook && selectedIds.size == 1) {
                            IconButton(onClick = {
                                val id = selectedIds.single()
                                viewModel.clearSelection()
                                onEditRecipeClick(id)
                            }) {
                                Icon(Icons.Filled.Edit, contentDescription = L10n.str(R.string.edit))
                            }
                        }
                        IconButton(onClick = { shareSelectionOnly = true }) {
                            Icon(Icons.Filled.Share, contentDescription = L10n.str(R.string.share))
                        }
                        if (!uiState.isLockedBook) {
                            IconButton(onClick = { showDeleteSelectedConfirm = true }) {
                                Icon(Icons.Filled.Delete, contentDescription = L10n.str(R.string.delete_selected))
                            }
                        }
                        IconButton(onClick = { showBulkEditSheet = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = L10n.str(R.string.more_actions))
                        }
                    }
                )
            } else {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (uiState.isReadOnlyBook) {
                                Icon(
                                    Icons.Filled.Lock,
                                    contentDescription = L10n.str(R.string.read_only_book),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(end = 8.dp).size(20.dp)
                                )
                            }
                            Text(uiState.bookName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = L10n.str(R.string.back)) }
                    },
                    actions = {
                        if (!searchVisible) {
                            IconButton(onClick = { searchOpen = true }) {
                                Icon(Icons.Filled.Search, contentDescription = L10n.str(R.string.search))
                            }
                        }
                        Box {
                            IconButton(onClick = { showViewModeMenu = true }) {
                                Icon(viewModeIcon(viewMode), contentDescription = L10n.str(R.string.view_x, viewMode.label))
                            }
                            DropdownMenu(expanded = showViewModeMenu, onDismissRequest = { showViewModeMenu = false }) {
                                RecipeListViewMode.entries.forEach { mode ->
                                    DropdownMenuItem(
                                        text = { Text(mode.label) },
                                        leadingIcon = { Icon(viewModeIcon(mode), contentDescription = null) },
                                        onClick = { showViewModeMenu = false; viewModel.setViewMode(mode) }
                                    )
                                }
                                HorizontalDivider()
                                GroupByCategoryItem(uiState.grouped) { showViewModeMenu = false; viewModel.setByCategory(it) }
                            }
                        }
                        IconButton(onClick = { showMenu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = L10n.str(R.string.more_options)) }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            if (uiState.groups.size > 1) {
                                DropdownMenuItem(
                                    text = { Text(L10n.str(R.string.expand_all)) },
                                    leadingIcon = { Icon(Icons.Filled.UnfoldMore, contentDescription = null) },
                                    onClick = { showMenu = false; viewModel.expandAllCategories() }
                                )
                                DropdownMenuItem(
                                    text = { Text(L10n.str(R.string.collapse_all)) },
                                    leadingIcon = { Icon(Icons.Filled.UnfoldLess, contentDescription = null) },
                                    onClick = { showMenu = false; viewModel.collapseAllCategories() }
                                )
                                HorizontalDivider()
                            }
                            if (!uiState.isLockedBook) {
                                DropdownMenuItem(
                                    text = { Text(L10n.str(R.string.edit_book)) },
                                    leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                                    onClick = { showMenu = false; onEditBookClick() }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(L10n.str(if (uiState.isPinned) R.string.unpin_this_book else R.string.pin_this_book)) },
                                leadingIcon = { Icon(if (uiState.isPinned) Icons.Outlined.PushPin else Icons.Filled.PushPin, contentDescription = null) },
                                onClick = { showMenu = false; viewModel.togglePinned() }
                            )
                            DropdownMenuItem(
                                text = { Text(L10n.str(R.string.share)) },
                                leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                                onClick = { showMenu = false; shareSelectionOnly = false }
                            )
                        }
                    }
                )
            }
        },
        floatingActionButton = {
            if (!selectionMode && !uiState.isLockedBook) {
                ExtendedFloatingActionButton(onClick = { showNewRecipeSheet = true }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text(L10n.str(R.string.new_recipe)) })
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            AnimatedVisibility(visible = searchVisible, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = filter.query,
                        onValueChange = viewModel::updateQuery,
                        modifier = Modifier.weight(1f).focusRequester(searchFocus),
                        placeholder = { Text(L10n.str(R.string.search_recipes_ingredients)) },
                        leadingIcon = { Icon(Icons.Filled.Search, null) },
                        singleLine = true
                    )
                    IconButton(onClick = { showFilters = true }) {
                        BadgedBox(badge = { if (filter.isActive) Badge { Text(filter.activeConditions().toString()) } }) {
                            Icon(Icons.Filled.FilterList, contentDescription = L10n.str(R.string.filters))
                        }
                    }
                    IconButton(onClick = { closeSearch() }) {
                        Icon(Icons.Filled.Close, contentDescription = L10n.str(R.string.close_search))
                    }
                }
                // Opening the search puts the cursor in the field, with the keyboard.
                LaunchedEffect(searchOpen) {
                    if (searchOpen && filter.query.isEmpty()) bestEffort { searchFocus.requestFocus() }
                }
            }

            if (searchVisible) {
                // Same as Search and Favourites: what is applied, how many and in what order.
                ActiveFilterChips(filter = filter, onChange = viewModel::applyFilter, onClearAll = { viewModel.clearFilters() })
                val shownCount = uiState.groups.sumOf { it.recipes.size }
                if (shownCount > 0) {
                    ResultsHeader(count = shownCount, sort = filter.sortOption, onSort = { viewModel.applyFilter(filter.copy(sortOption = it)) })
                }
            }

            if (uiState.groups.isEmpty()) {
                if (uiState.totalCount == 0) {
                    EmptyState(
                        icon = Icons.AutoMirrored.Outlined.MenuBook,
                        title = L10n.str(R.string.empty_book_title),
                        body = L10n.str(R.string.empty_book_body),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (!uiState.isLockedBook) {
                            Button(onClick = { showNewRecipeSheet = true }) { ButtonContent(Icons.Filled.Add, L10n.str(R.string.new_recipe)) }
                        }
                    }
                } else {
                    EmptyState(
                        icon = Icons.Filled.SearchOff,
                        title = L10n.str(R.string.no_results),
                        body = L10n.str(R.string.no_recipes_match_search_filters),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        OutlinedButton(onClick = { viewModel.clearFilters() }) { Text(L10n.str(R.string.clear_filters)) }
                    }
                }
            } else if (viewMode == RecipeListViewMode.GRID) {
                // Two columns on a phone, more on a tablet, so cards keep their size.
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(160.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (uiState.isReadOnlyBook) {
                        item(key = "locked", span = { GridItemSpan(maxLineSpan) }) { ReadOnlyNotice(L10n.str(R.string.read_only_book_notice)) }
                    }
                    if (uiState.bookDescription.isNotBlank() || uiState.bookAuthor.isNotBlank()) {
                        item(key = "about", span = { GridItemSpan(maxLineSpan) }) { BookAbout(uiState.bookDescription, uiState.bookAuthor) }
                    }
                    uiState.groups.forEach { group ->
                        val collapsed = uiState.grouped && collapsingEnabled && group.categoryName in collapsedCategories
                        if (uiState.grouped) item(key = "header_${group.categoryName}", span = { GridItemSpan(maxLineSpan) }) {
                            CategoryHeader(
                                name = displayCategoryName(group.categoryName),
                                count = group.recipes.size,
                                collapsed = collapsed,
                                enabled = collapsingEnabled,
                                onToggle = { viewModel.toggleCategory(group.categoryName) }
                            )
                        }
                        if (!collapsed) items(group.recipes, key = { it.id }) { recipe ->
                            RecipeGridCard(
                                recipe = recipe,
                                selectionMode = selectionMode,
                                isSelected = recipe.id in selectedIds,
                                onClick = {
                                    if (selectionMode) viewModel.toggleSelection(recipe.id) else onRecipeClick(recipe.id)
                                },
                                onLongClick = { viewModel.startSelection(recipe.id) },
                                onToggleFavorite = { viewModel.toggleFavorite(recipe.id, recipe.isFavorite) }
                            )
                        }
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) { Spacer(modifier = Modifier.padding(40.dp)) }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (uiState.isReadOnlyBook) {
                        item(key = "locked") { ReadOnlyNotice(L10n.str(R.string.read_only_book_notice)) }
                    }
                    if (uiState.bookDescription.isNotBlank() || uiState.bookAuthor.isNotBlank()) {
                        item(key = "about") { BookAbout(uiState.bookDescription, uiState.bookAuthor) }
                    }
                    uiState.groups.forEach { group ->
                        val collapsed = uiState.grouped && collapsingEnabled && group.categoryName in collapsedCategories
                        if (uiState.grouped) item(key = "header_${group.categoryName}") {
                            CategoryHeader(
                                name = displayCategoryName(group.categoryName),
                                count = group.recipes.size,
                                collapsed = collapsed,
                                enabled = collapsingEnabled,
                                onToggle = { viewModel.toggleCategory(group.categoryName) }
                            )
                        }
                        if (!collapsed) items(group.recipes, key = { it.id }) { recipe ->
                            RecipeCard(
                                recipe = recipe,
                                compact = viewMode == RecipeListViewMode.COMPACT,
                                selectionMode = selectionMode,
                                isSelected = recipe.id in selectedIds,
                                onClick = {
                                    if (selectionMode) viewModel.toggleSelection(recipe.id) else onRecipeClick(recipe.id)
                                },
                                onLongClick = { viewModel.startSelection(recipe.id) },
                                onToggleFavorite = { viewModel.toggleFavorite(recipe.id, recipe.isFavorite) }
                            )
                        }
                    }
                    item { Spacer(modifier = Modifier.padding(40.dp)) }
                }
            }
        }
    }

    shareSelectionOnly?.let { selectionOnly ->
        val accent = MaterialTheme.colorScheme.primary.toArgb()
        val single = selectionOnly && selectedIds.size == 1
        val actions = when {
            // One recipe: every option, as on the recipe itself.
            single -> ShareAction.entries.toList()
            // Several recipes: one document or one copy (a recipe is sent to someone one at a time).
            selectionOnly -> listOf(ShareAction.PDF, ShareAction.SAVE_COPY)
            // The whole book; a pack is not sent (whoever receives it can install it).
            uiState.isPackBook -> listOf(ShareAction.PDF, ShareAction.SAVE_COPY)
            else -> listOf(ShareAction.SEND_FILE, ShareAction.LINK, ShareAction.PDF, ShareAction.SAVE_COPY)
        }
        val title = when {
            single -> uiState.groups.flatMap { it.recipes }.firstOrNull { it.id in selectedIds }?.name.orEmpty()
            selectionOnly -> selectedRecipesText(selectedIds.size)
            else -> uiState.bookName
        }
        ShareSheet(
            title = title,
            actions = actions,
            onAction = { action ->
                if (selectionOnly) viewModel.shareSelectedAs(context, action, accent) else viewModel.shareBookAs(context, action)
            },
            onDismiss = { shareSelectionOnly = null }
        )
    }

    pendingCollection?.let { collection ->
        ImportRecipesDialog(
            collection = collection,
            // This book first and chosen by default: the file was picked from it.
            books = listOf(viewModel.bookId to uiState.bookName) + targetBooks.map { it.id to it.name },
            initialTarget = viewModel.bookId,
            onConfirm = { target ->
                viewModel.confirmCollectionImport(context, target) { message -> scope.launch { snackbarHostState.showSnackbar(message) } }
            },
            onDismiss = { viewModel.dismissCollectionImport() }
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
                    resultCount = uiState.groups.sumOf { it.recipes.size },
                    onShowResults = {
                        scope.launch { sheetState.hide() }.invokeOnCompletion { showFilters = false }
                    }
                )
            }
        }
    }

    if (showNewRecipeSheet) {
        ModalBottomSheet(onDismissRequest = { showNewRecipeSheet = false }, sheetState = newRecipeSheetState) {
            Column(modifier = Modifier.keepScrollInSheet()) {
                NewRecipeSourceSheet(
                    onManualClick = { showNewRecipeSheet = false; onAddRecipeClick() },
                    onFileClick = { showNewRecipeSheet = false; importRecipeLauncher.launch(BACKUP_MIME_TYPES) },
                    onPhotoClick = { showNewRecipeSheet = false; showPhotoSourceSheet = true },
                    onSearchDishClick = { showNewRecipeSheet = false; onSearchDishClick() },
                    onUrlClick = { showNewRecipeSheet = false; showUrlImportDialog = true },
                    aiEnabled = rememberAiReady()
                )
            }
        }
    }

    if (showUrlImportDialog) {
        var url by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showUrlImportDialog = false },
            title = { Text(L10n.str(R.string.import_recipe_url)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        L10n.str(R.string.paste_link_recipe_website_ai),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("URL") },
                        placeholder = { Text("https://...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmedUrl = url.trim()
                        showUrlImportDialog = false
                        if (trimmedUrl.isNotBlank()) onAddRecipeFromUrl(trimmedUrl)
                    }
                ) { Text(L10n.str(R.string.import_action)) }
            },
            dismissButton = {
                TextButton(onClick = { showUrlImportDialog = false }) { Text(L10n.str(R.string.cancel)) }
            }
        )
    }

    if (showPhotoSourceSheet) {
        ModalBottomSheet(onDismissRequest = { showPhotoSourceSheet = false }, sheetState = photoSheetState) {
            Column(modifier = Modifier.keepScrollInSheet()) {
                PhotoSourceSheet(
                    title = L10n.str(R.string.recipes_from_photos),
                    onCameraClick = {
                        showPhotoSourceSheet = false
                        cameraCapture.launch()
                    },
                    onGalleryClick = {
                        showPhotoSourceSheet = false
                        galleryPickerForPhotoImport.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                )
            }
        }
    }

    if (showAddAnotherPageDialog) {
        AlertDialog(
            onDismissRequest = { showAddAnotherPageDialog = false },
            title = { Text(L10n.plural(R.plurals.another_photo_title_n, capturedPageUris.size)) },
            text = { Text(L10n.str(R.string.another_photo_body)) },
            confirmButton = {
                TextButton(onClick = {
                    showAddAnotherPageDialog = false
                    cameraCapture.launch()
                }) { Text(L10n.str(R.string.take_another_photo)) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        showAddAnotherPageDialog = false
                        capturedPageUris.clear()
                    }) { Text(L10n.str(R.string.cancel)) }
                    TextButton(onClick = {
                        showAddAnotherPageDialog = false
                        onAddRecipesFromPhotos(capturedPageUris.toList())
                        capturedPageUris.clear()
                    }) { Text(L10n.str(R.string.continue_action)) }
                }
            }
        )
    }

    if (showBulkEditSheet && selectionMode) {
        val categoryNames by viewModel.categoryNames.collectAsStateWithLifecycle()
        val targetBooks by viewModel.targetBooks.collectAsStateWithLifecycle()
        val aiRecalculation by viewModel.aiRecalculationAvailable.collectAsStateWithLifecycle()
        val showMessage: (String) -> Unit = { message -> scope.launch { snackbarHostState.showSnackbar(message) } }
        BulkEditSheet(
            count = selectedIds.size,
            categories = categoryNames,
            books = targetBooks,
            aiAvailable = aiRecalculation,
            onDismiss = { showBulkEditSheet = false },
            onCategory = { viewModel.bulkSetCategory(it, showMessage) },
            onDifficulty = { viewModel.bulkSetDifficulty(it, showMessage) },
            onServings = { servings, scale -> viewModel.bulkSetServings(servings, scale, showMessage) },
            onSource = { viewModel.bulkSetSource(it, showMessage) },
            onFavorite = { viewModel.bulkSetFavorite(it, showMessage) },
            onMove = { viewModel.bulkMoveTo(it, showMessage) },
            onCopy = { viewModel.bulkCopyTo(context, it, showMessage) },
            onShopping = { viewModel.bulkAddToShoppingList(showMessage) },
            onRecalculateAi = { viewModel.bulkRecalculateAi(showMessage) },
            readOnly = uiState.isLockedBook,
            allFavorite = uiState.groups.flatMap { it.recipes }.filter { it.id in selectedIds }.all { it.isFavorite },
            onSelectAll = viewModel::selectAll.takeIf { selectedIds.size < uiState.groups.sumOf { it.recipes.size } },
            onPolish = {
                onPolishRecipes(selectedIds.toList())
                viewModel.clearSelection()
            }.takeIf { aiEnabled }
        )
    }

    if (showDeleteSelectedConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteSelectedConfirm = false },
            title = { Text(L10n.str(R.string.delete_recipes)) },
            text = { Text(L10n.str(R.string.sure_want_delete_x_recipes, selectedIds.size)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteSelected()
                    showDeleteSelectedConfirm = false
                }) { Text(L10n.str(R.string.delete_2), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteSelectedConfirm = false }) { Text(L10n.str(R.string.cancel)) }
            }
        )
    }
}

private fun viewModeIcon(mode: RecipeListViewMode): ImageVector = when (mode) {
    RecipeListViewMode.COMPACT -> Icons.Filled.ViewHeadline
    RecipeListViewMode.NORMAL -> Icons.Filled.ViewAgenda
    RecipeListViewMode.GRID -> Icons.Filled.GridView
}

/** "Group by category" in the menu of a book, on the phone or online. */
@Composable
internal fun GroupByCategoryItem(grouped: Boolean, onChange: (Boolean) -> Unit) {
    DropdownMenuItem(
        text = { Text(L10n.str(R.string.group_by_category)) },
        leadingIcon = { Icon(Icons.Filled.Category, contentDescription = null) },
        trailingIcon = { Checkbox(checked = grouped, onCheckedChange = null) },
        onClick = { onChange(!grouped) }
    )
}

/**
 * Category title in a book's recipe list. Tapping it collapses or expands the category; while
 * searching or filtering ([enabled] false) every category stays open and the arrow is hidden.
 */
@Composable
internal fun CategoryHeader(name: String, count: Int?, collapsed: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val rotation by animateFloatAsState(if (collapsed) -90f else 0f, label = "categoryArrow")
    val state = L10n.str(if (collapsed) R.string.collapsed else R.string.expanded)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onToggle)
            .semantics { if (enabled) stateDescription = state }
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Name and count share all the free width, so the arrow always sits at the end of the row.
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (count != null) Text(
                text = "  $count",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (enabled) {
            Icon(
                Icons.Filled.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.rotate(rotation)
            )
        }
    }
}
