package org.calamares.miga.ui.detail

import org.calamares.miga.ui.common.iconPainter


import androidx.compose.material.icons.filled.Cloud

import androidx.compose.material.icons.filled.Lock

import org.calamares.miga.ui.components.keepScrollInSheet
import androidx.compose.runtime.snapshotFlow
import org.calamares.miga.data.allergens.AllergenAnalysis
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material.icons.filled.AutoAwesome
import kotlinx.coroutines.launch
import org.calamares.miga.ui.components.AdaptiveScaffold
import org.calamares.miga.ui.components.ErrorMessage
import org.calamares.miga.L10n
import org.calamares.miga.R
import androidx.compose.foundation.layout.heightIn
import org.calamares.miga.ui.components.sheetContentHeight
import androidx.compose.material3.ModalBottomSheet
import org.calamares.miga.data.tips.CookingTips
import org.calamares.miga.data.tips.tipsForRecipe
import org.calamares.miga.ui.tips.RecipeTipsContent
import org.calamares.miga.ui.components.AiContentNotice
import org.calamares.miga.ui.components.rememberAiReady
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import org.calamares.miga.ui.online.OnlineRecipeStatus
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.calamares.miga.data.export.FileExports
import org.calamares.miga.ui.components.ShareSheet
import org.calamares.miga.data.export.ShareAction
import org.calamares.miga.data.model.Recipe
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecipeDetailScreen(
    viewModel: RecipeDetailViewModel,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    active: Boolean = true,
    onOpenCookMode: (recipe: Recipe, ttsVoiceName: String?) -> Unit,
    onOpenPhoto: (recipe: Recipe, index: Int) -> Unit,
    onOpenTips: () -> Unit = {}
) {
    val recipe by viewModel.recipe.collectAsStateWithLifecycle()
    val recipeBooks by viewModel.recipeBooks.collectAsStateWithLifecycle()
    val ttsVoiceName by viewModel.ttsVoiceName.collectAsStateWithLifecycle()
    val healthState by viewModel.healthState.collectAsStateWithLifecycle()
    val canRecalculateAnalysis by viewModel.canRecalculateAnalysis.collectAsStateWithLifecycle()
    val nutritionState by viewModel.nutritionState.collectAsStateWithLifecycle()
    val carbPortionGrams by viewModel.carbPortionGrams.collectAsStateWithLifecycle()
    val healthPrefs by viewModel.healthPrefs.collectAsStateWithLifecycle()
    val portionPlan by viewModel.portionPlan.collectAsStateWithLifecycle()
    var showAllergensFromMenu by remember { mutableStateOf(false) }
    val substitutionDialogState by viewModel.substitutionDialogState.collectAsStateWithLifecycle()
    val polishState by viewModel.polishState.collectAsStateWithLifecycle()
    val polishInBackground by viewModel.polishInBackground.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val aiEnabled = rememberAiReady()
    val context = LocalContext.current
    var showMenu by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    /** Choosing a book to move (false) or copy (true) the recipe to; null when not asked. */
    var bookDialogCopies by remember { mutableStateOf<Boolean?>(null) }
    var showShareSheet by remember { mutableStateOf(false) }
    var showTipsSheet by remember { mutableStateOf(false) }
    /** "Edit" on a recipe that cannot be changed here: why, and the ways out. */
    var showReadOnlyEdit by remember { mutableStateOf(false) }
    val savedTips by viewModel.savedTips.collectAsStateWithLifecycle()
    val onlineStatus by viewModel.onlineStatus.collectAsStateWithLifecycle()
    val onlinePinned by viewModel.onlinePinned.collectAsStateWithLifecycle()
    // Without a connection an online recipe shows this phone's copy: said once.
    LaunchedEffect(onlineStatus) {
        if ((onlineStatus as? OnlineRecipeStatus.Ready)?.fromCache == true) snackbarHostState.showSnackbar(L10n.str(R.string.online_recipe_from_cache))
    }
    // The recipe's own tips, when it has them, and the bundled ones that fit it.
    val ownTips = remember(recipe) { recipe?.let(::ownCookingTips).orEmpty() }
    val generalTips = remember(recipe) { recipe?.let { tipsForRecipe(it, CookingTips.all()) }.orEmpty() }
    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    /**
     * The top bar turns from transparent (over the photo) to solid once the content scrolls under
     * the photo.
     */
    val headerScrolled by remember { derivedStateOf { scrollState.value > with(density) { (HEADER_HEIGHT - 96.dp).toPx() } } }

    // Only for the recipe on screen, not for the neighbours a swipe shows for a moment.
    LaunchedEffect(active) {
        if (active) {
            viewModel.fetchHealthinessIfNeeded()
            viewModel.fetchNutritionIfNeeded()
        }
    }

    fun addToShoppingList() {
        viewModel.addIngredientsToShoppingList()
        Toast.makeText(context, L10n.str(R.string.added_shopping_list), Toast.LENGTH_SHORT).show()
    }

    AdaptiveScaffold(
        contentWindowInsets = WindowInsets(0.dp),
        snackbarHost = { SnackbarHost(snackbarHostState, modifier = Modifier.navigationBarsPadding()) },
        floatingActionButton = {
            if (recipe?.stepGroups?.any { it.instructions.isNotEmpty() } == true) {
                // Full at the top and while scrolling up; only the icon while reading down, so it
                // covers less of the text.
                var lastScroll by remember { mutableIntStateOf(0) }
                var fabExpanded by remember { mutableStateOf(true) }
                LaunchedEffect(scrollState) {
                    snapshotFlow { scrollState.value }.collect { value ->
                        fabExpanded = value < 48 || value < lastScroll
                        lastScroll = value
                    }
                }
                ExtendedFloatingActionButton(
                    onClick = { recipe?.let { onOpenCookMode(it, ttsVoiceName) } },
                    expanded = fabExpanded,
                    icon = { Icon(Icons.Filled.PlayArrow, contentDescription = L10n.str(R.string.cooking_mode).takeIf { !fabExpanded }) },
                    text = { Text(L10n.str(R.string.cooking_mode)) },
                    modifier = Modifier.navigationBarsPadding()
                )
            }
        }
    ) { padding ->
        val current = recipe
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            val status = onlineStatus
            if (current == null && (status is OnlineRecipeStatus.Failed || status == OnlineRecipeStatus.Gone)) {
                // An online recipe that could not be fetched, and is not kept on this phone.
                Column(
                    modifier = Modifier.fillMaxSize().statusBarsPadding().padding(start = 24.dp, end = 24.dp, top = 72.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Filled.CloudOff, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (status is OnlineRecipeStatus.Failed) {
                        Text(
                            L10n.str(if (status.offline) R.string.online_recipe_offline else R.string.online_recipe_failed),
                            style = MaterialTheme.typography.titleMedium
                        )
                        ErrorMessage(status.reason, onRetry = { viewModel.retryOnline() })
                    } else {
                        Text(L10n.str(R.string.online_recipe_gone), style = MaterialTheme.typography.titleMedium)
                    }
                }
            } else if (current == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                val book = recipeBooks.firstOrNull { it.id == current.recipeBookId }
                RecipeDetailContent(
                    recipe = current,
                    // Read only, with the way out: an online recipe, or one of a book the server locked.
                    notice = when {
                        viewModel.isOnline -> ReadOnlyInfo(
                            L10n.str(R.string.online_recipe_notice),
                            Icons.Filled.Cloud,
                            listOf(
                                L10n.str(R.string.save_copy_in_my_book) to { bookDialogCopies = true },
                                L10n.str(R.string.download_the_book) to {
                                    viewModel.downloadOnlineBook() { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
                                }
                            )
                        )
                        book?.readOnly == true -> ReadOnlyInfo(
                            L10n.str(R.string.read_only_book_notice),
                            Icons.Filled.Lock,
                            listOf(L10n.str(R.string.save_copy_in_my_book) to { bookDialogCopies = true })
                        )
                        else -> null
                    },
                    scrollState = scrollState,
                    healthState = healthState,
                    onRetryHealth = { viewModel.retryHealthCheck() },
                    nutritionState = nutritionState,
                    onRetryNutrition = { viewModel.retryNutritionCheck() },
                    carbPortionGrams = carbPortionGrams,
                    health = healthPrefs,
                    portionPlan = portionPlan,
                    onRecalculateAnalysis = { viewModel.recalculateAnalysis() }.takeIf { canRecalculateAnalysis },
                    onSubstituteIngredient = { name: String -> viewModel.findSubstitutesFor(name) }.takeIf { aiEnabled },
                    onRatingChange = { stars -> viewModel.setRating(stars) },
                    onAddToShoppingList = { addToShoppingList() },
                    onPhotoClick = { index -> onOpenPhoto(current, index) },
                    tipCount = ownTips.size.takeIf { it > 0 } ?: generalTips.size,
                    ownTips = ownTips.isNotEmpty(),
                    onShowTips = { showTipsSheet = true },
                    // An online recipe has no row here to keep notes on.
                    journalActions = remember(viewModel) {
                        JournalActions(
                            onAdd = viewModel::addJournalNote,
                            onEdit = viewModel::editJournalNote,
                            onDelete = viewModel::deleteJournalNote
                        ).takeIf { !viewModel.isOnline }
                    }
                )
            }

            // Top bar drawn over the photo.
            val barColor by animateColorAsState(
                if (headerScrolled || current?.coverPhotoUri == null) MaterialTheme.colorScheme.surface else Color.Transparent,
                label = "detailBar"
            )
            // Pack, online and locked recipes are read-only: they are copied, never edited.
            val currentBook = recipeBooks.firstOrNull { it.id == current?.recipeBookId }
            val currentBookIsPack = viewModel.isOnline || currentBook?.isLocked == true
            // Locked by the server or online: "Edit" explains why not and offers a copy.
            val explainsEdit = viewModel.isOnline || currentBook?.readOnly == true
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(barColor)
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val onPhoto = !headerScrolled && current?.coverPhotoUri != null
                HeaderIconButton(onPhoto = onPhoto, onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = L10n.str(R.string.back))
                }
                Text(
                    text = if (headerScrolled) current?.name.orEmpty() else "",
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                )
                HeaderIconButton(onPhoto = onPhoto, onClick = { viewModel.toggleFavorite() }) {
                    Icon(
                        imageVector = if (current?.isFavorite == true) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = L10n.str(R.string.favourite),
                        tint = if (current?.isFavorite == true) MaterialTheme.colorScheme.primary else LocalContentColor.current
                    )
                }
                HeaderIconButton(onPhoto = onPhoto, onClick = { showShareSheet = true }) {
                    Icon(Icons.Filled.Share, contentDescription = L10n.str(R.string.share))
                }
                // The same as "More actions" of one selected recipe; a pack recipe is only copied.
                Box {
                    HeaderIconButton(onPhoto = onPhoto, onClick = { showMenu = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = L10n.str(R.string.more_options))
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        if (explainsEdit) {
                            DropdownMenuItem(
                                text = { Text(L10n.str(R.string.edit)) },
                                leadingIcon = { Icon(Icons.Filled.Lock, null) },
                                onClick = { showMenu = false; showReadOnlyEdit = true }
                            )
                        }
                        if (!currentBookIsPack) {
                            DropdownMenuItem(text = { Text(L10n.str(R.string.edit)) }, leadingIcon = { Icon(Icons.Filled.Edit, null) }, onClick = { showMenu = false; onEdit() })
                            if (aiEnabled) {
                                DropdownMenuItem(
                                    // While it runs in the background, the same item shows its progress again.
                                    text = { Text(L10n.str(if (polishInBackground) R.string.polish_show_progress else R.string.polish_menu)) },
                                    leadingIcon = { Icon(Icons.Filled.AutoAwesome, null) },
                                    onClick = {
                                        showMenu = false
                                        if (polishInBackground) viewModel.showPolishProgress() else viewModel.polishRecipe()
                                    }
                                )
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(L10n.str(R.string.move_another_book)) },
                                leadingIcon = { Icon(Icons.Filled.Folder, null) },
                                onClick = { showMenu = false; bookDialogCopies = false }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(L10n.str(if (viewModel.isOnline) R.string.online_save_to_book else R.string.bulk_copy)) },
                            leadingIcon = { Icon(Icons.Filled.ContentCopy, null) },
                            onClick = { showMenu = false; bookDialogCopies = true }
                        )
                        if (viewModel.isOnline && current != null) {
                            DropdownMenuItem(
                                text = { Text(L10n.str(if (onlinePinned) R.string.online_unpin else R.string.online_pin)) },
                                leadingIcon = { Icon(if (onlinePinned) Icons.Filled.DownloadDone else Icons.Filled.Download, null) },
                                onClick = {
                                    showMenu = false
                                    viewModel.setOnlinePinned(!onlinePinned)
                                    Toast.makeText(context, L10n.str(if (onlinePinned) R.string.online_unpinned else R.string.online_pinned), Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(L10n.str(R.string.bulk_add_to_shopping)) },
                            leadingIcon = { Icon(Icons.Filled.ShoppingCart, null) },
                            onClick = { showMenu = false; addToShoppingList() }
                        )
                        DropdownMenuItem(
                            text = { Text(L10n.str(R.string.allergens_menu)) },
                            leadingIcon = { Icon(iconPainter(R.drawable.ic_allergen_gluten), null) },
                            onClick = { showMenu = false; showAllergensFromMenu = true }
                        )
                        if (!currentBookIsPack) {
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(L10n.str(R.string.delete_2), color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                onClick = { showMenu = false; showDeleteConfirm = true }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showReadOnlyEdit) {
        AlertDialog(
            onDismissRequest = { showReadOnlyEdit = false },
            icon = { Icon(if (viewModel.isOnline) Icons.Filled.Cloud else Icons.Filled.Lock, contentDescription = null) },
            title = { Text(L10n.str(R.string.read_only_edit_title)) },
            text = { Text(L10n.str(if (viewModel.isOnline) R.string.online_edit_body else R.string.read_only_edit_body)) },
            confirmButton = {
                TextButton(onClick = { showReadOnlyEdit = false; bookDialogCopies = true }) { Text(L10n.str(R.string.save_copy_in_my_book)) }
            },
            dismissButton = {
                if (viewModel.isOnline) {
                    TextButton(onClick = {
                        showReadOnlyEdit = false
                        viewModel.downloadOnlineBook() { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
                    }) { Text(L10n.str(R.string.download_the_book)) }
                } else {
                    TextButton(onClick = { showReadOnlyEdit = false }) { Text(L10n.str(R.string.cancel)) }
                }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(L10n.str(R.string.delete_recipe)) },
            text = { Text(L10n.str(R.string.sure_want_delete_x_cant, recipe?.name)) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    viewModel.deleteRecipe(onDeleted = onBack)
                }) { Text(L10n.str(R.string.delete_2), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text(L10n.str(R.string.cancel)) }
            }
        )
    }

    recipe?.let { current ->
        RecipePolishDialog(
            state = polishState,
            recipe = current,
            onApply = {
                viewModel.applyPolish {
                    scope.launch {
                        val result = snackbarHostState.showSnackbar(
                            message = L10n.str(R.string.polish_applied),
                            actionLabel = L10n.str(R.string.undo),
                            duration = SnackbarDuration.Long
                        )
                        if (result == SnackbarResult.ActionPerformed) viewModel.undoPolish()
                    }
                }
            },
            onRetry = { viewModel.polishRecipe() },
            onDismiss = { viewModel.dismissPolish() },
            onHide = { viewModel.hidePolishProgress() },
            onCancel = { viewModel.cancelPolish() }
        )
    }

    if (showAllergensFromMenu) {
        recipe?.let { current -> AllergenSheet(remember(current.ingredientGroups) { AllergenAnalysis.ofRecipe(current) }) { showAllergensFromMenu = false } }
    }

    if (showTipsSheet && (ownTips.isNotEmpty() || generalTips.isNotEmpty())) {
        ModalBottomSheet(onDismissRequest = { showTipsSheet = false }, sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))) {
            Column(modifier = Modifier.keepScrollInSheet()) {
                // Capped by the window, not the sheet, so the sheet doesn't bounce (see sheetContentHeight).
                Column(modifier = Modifier.heightIn(max = sheetContentHeight(0.9f)).verticalScroll(rememberScrollState())) {
                    RecipeTipsContent(
                        own = ownTips,
                        general = generalTips,
                        source = recipe?.source.orEmpty(),
                        saved = savedTips,
                        onSavedChange = { id, saved ->
                            viewModel.setTipSaved(id, saved)
                            // An own tip saved goes to the tips library, as an imported one.
                            if (saved) ownTips.firstOrNull { it.id == id }?.let { tip -> recipe?.let { viewModel.addOwnTipToLibrary(tip, it) } }
                        },
                        onSeeAll = { showTipsSheet = false; onOpenTips() }
                    )
                }
            }
        }
    }

    if (showShareSheet) {
        recipe?.let { current ->
            val accent = MaterialTheme.colorScheme.primary.toArgb()
            ShareSheet(
                title = current.name,
                actions = ShareAction.entries.toList(),
                onAction = { action ->
                    if (!FileExports.shareRecipeAs(context, current, action, accent)) {
                        Toast.makeText(context, L10n.str(R.string.pdf_already_running), Toast.LENGTH_SHORT).show()
                    }
                },
                onDismiss = { showShareSheet = false }
            )
        }
    }

    val recipeForMove = recipe
    val copying = bookDialogCopies
    if (copying != null && recipeForMove != null) {
        val otherBooks = recipeBooks.filter { it.id != recipeForMove.recipeBookId && it.acceptsRecipes }
        val dialogTitle = L10n.str(if (copying && viewModel.isOnline) R.string.online_save_to_book else if (copying) R.string.bulk_copy else R.string.move_another_book)
        AlertDialog(
            onDismissRequest = { bookDialogCopies = null },
            title = { Text(dialogTitle) },
            text = {
                if (otherBooks.isEmpty()) {
                    Text(L10n.str(R.string.dont_have_other_recipe_books))
                } else {
                    Column {
                        otherBooks.forEach { book ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        bookDialogCopies = null
                                        if (copying) {
                                            viewModel.copyToBook(book.id)
                                            Toast.makeText(context, L10n.str(R.string.recipe_copied_to_x, book.name), Toast.LENGTH_SHORT).show()
                                        } else {
                                            viewModel.moveToBook(book.id)
                                        }
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(selected = false, onClick = null)
                                Text(book.name, modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { bookDialogCopies = null }) { Text(L10n.str(R.string.close)) }
            }
        )
    }

    if (substitutionDialogState != SubstitutionDialogState.Hidden) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissSubstitutionDialog() },
            title = { Text(L10n.str(R.string.substitute_x, substitutionDialogState.ingredientNameOrNull().orEmpty())) },
            text = {
                when (val state = substitutionDialogState) {
                    is SubstitutionDialogState.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(
                            L10n.str(R.string.finding_substitutes_ai),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(start = 12.dp)
                        )
                    }
                    is SubstitutionDialogState.NotConfigured -> Text(L10n.str(R.string.set_up_ai_provider_settings))
                    is SubstitutionDialogState.Error -> ErrorMessage(state.reason, onRetry = { viewModel.findSubstitutesFor(state.ingredientName) })
                    is SubstitutionDialogState.Loaded -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        AiContentNotice(
                            feature = L10n.str(R.string.ingredient_substitution),
                            content = { "${state.ingredientName}: " + state.substitutions.joinToString("; ") { "${it.substitute} (${it.notes})" } }
                        )
                        state.substitutions.forEach { substitution ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(substitution.substitute, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    substitution.notes,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    SubstitutionDialogState.Hidden -> Unit
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.dismissSubstitutionDialog() }) { Text(L10n.str(R.string.close)) }
            }
        )
    }
}

private fun SubstitutionDialogState.ingredientNameOrNull(): String? = when (this) {
    is SubstitutionDialogState.Loading -> ingredientName
    is SubstitutionDialogState.Loaded -> ingredientName
    is SubstitutionDialogState.NotConfigured -> ingredientName
    is SubstitutionDialogState.Error -> ingredientName
    SubstitutionDialogState.Hidden -> null
}

/** Top bar button: over the photo it gets a translucent circle so it reads on any image. */
@Composable
private fun HeaderIconButton(onPhoto: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    val container = if (onPhoto) Color.Black.copy(alpha = 0.35f) else Color.Transparent
    val tint = if (onPhoto) Color.White else MaterialTheme.colorScheme.onSurface
    IconButton(
        onClick = onClick,
        colors = IconButtonDefaults.iconButtonColors(containerColor = container, contentColor = tint)
    ) { content() }
}
