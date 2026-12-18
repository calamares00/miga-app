package org.calamares.miga.ui.shoppinglist

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import org.calamares.miga.bestEffort
import org.calamares.miga.ui.components.GRID_CONTENT_WIDTH
import androidx.compose.material3.VerticalDivider
import androidx.compose.foundation.layout.BoxWithConstraints
import org.calamares.miga.ui.components.AdaptiveScaffold
import org.calamares.miga.ui.components.ButtonContent
import org.calamares.miga.L10n
import org.calamares.miga.R
import android.Manifest
import android.content.pm.PackageManager
import android.speech.SpeechRecognizer
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.HideImage
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Store
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.calamares.miga.data.model.DEFAULT_SHOPPING_LIST_UID
import org.calamares.miga.data.model.ParsedShoppingEntry
import org.calamares.miga.data.model.ShoppingEntryParser
import org.calamares.miga.data.model.ShoppingListItem
import org.calamares.miga.data.model.ShoppingStore
import org.calamares.miga.data.model.ShoppingSuggestions
import org.calamares.miga.data.model.TemplateItem
import org.calamares.miga.data.share.ShoppingIntentEvent
import org.calamares.miga.data.share.ShoppingIntents
import org.calamares.miga.data.share.ShoppingListShareCodec
import org.calamares.miga.data.voice.DictationResult
import org.calamares.miga.data.voice.SpeechDictation
import org.calamares.miga.ui.components.rememberDictationLanguage
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** From this width (Material's "expanded" window) the lists are shown beside the items. */
private val LISTS_PANE_MIN_WIDTH = 840.dp
private val LISTS_PANE_WIDTH = 320.dp
private const val SHARED_SYNC_INTERVAL_MILLIS = 20_000L

/**
 * Shopping list. The top area only holds what is used daily (type, dictate, scan and an "Explore"
 * button that opens the catalogue, Open Food Facts, templates and bulk add in one sheet). The title
 * switches lists and the menu keeps share, stores, photos and clear.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShoppingListScreen(viewModel: ShoppingListViewModel) {
    val groups by viewModel.groups.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val catalogNames by viewModel.catalogNames.collectAsStateWithLifecycle()
    val templates by viewModel.templates.collectAsStateWithLifecycle()
    val imagesEnabled by viewModel.imagesEnabled.collectAsStateWithLifecycle()
    val stores by viewModel.stores.collectAsStateWithLifecycle()
    val selectedStore by viewModel.selectedStore.collectAsStateWithLifecycle()
    val categoryNames by viewModel.ingredientCategoryNames.collectAsStateWithLifecycle()
    val lists by viewModel.lists.collectAsStateWithLifecycle()
    val listCounts by viewModel.listCounts.collectAsStateWithLifecycle()
    val selectedListUid by viewModel.selectedListUid.collectAsStateWithLifecycle()
    val author by viewModel.author.collectAsStateWithLifecycle()
    val intentEvent by ShoppingIntents.event.collectAsStateWithLifecycle()
    val sections by viewModel.sections.collectAsStateWithLifecycle()
    val grouping by viewModel.grouping.collectAsStateWithLifecycle()
    val usualItems by viewModel.usualItems.collectAsStateWithLifecycle()
    val currentListName = lists.firstOrNull { it.uid == selectedListUid }?.name ?: L10n.str(R.string.shopping)

    var quickText by remember { mutableStateOf("") }
    var shopMode by rememberSaveable { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showQuickAdd by remember { mutableStateOf(false) }
    var showFinish by remember { mutableStateOf(false) }
    var addSheetTab by remember { mutableStateOf<AddTab?>(null) }
    var addSheetQuery by remember { mutableStateOf("") }
    var showLists by remember { mutableStateOf(false) }
    /** Whether the lists are on screen beside the items, so the title does not open them. */
    var listsPaneShown by remember { mutableStateOf(false) }
    var deletingCurrentList by remember { mutableStateOf(false) }
    var showShare by remember { mutableStateOf(false) }
    var showStores by remember { mutableStateOf(false) }
    var editingStore by remember { mutableStateOf<ShoppingStore?>(null) }
    var showClearAllConfirm by remember { mutableStateOf(false) }
    var showTemplates by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<ShoppingListItem?>(null) }
    var showSaveTemplate by remember { mutableStateOf(false) }
    var showNewTemplate by remember { mutableStateOf(false) }
    var editingTemplateId by remember { mutableStateOf<Long?>(null) }
    var templateTarget by remember { mutableStateOf<TemplateItem?>(null) }
    var productDetail by remember { mutableStateOf<ShoppingListItem?>(null) }
    var qrShareEntries by remember { mutableStateOf<List<ParsedShoppingEntry>?>(null) }
    var scannedEntries by remember { mutableStateOf<List<ParsedShoppingEntry>?>(null) }
    var collapsed by remember { mutableStateOf(setOf<String>()) }
    val dictationLanguage = rememberDictationLanguage()
    val quickAddFocus = remember { FocusRequester() }

    val view = LocalView.current
    DisposableEffect(shopMode) {
        view.keepScreenOn = shopMode
        onDispose { view.keepScreenOn = false }
    }
    val totalCount = sections.totalCount
    // At the shop the trolley starts folded: what matters is what is left.
    LaunchedEffect(shopMode) {
        collapsed = if (shopMode) collapsed + CART_KEY else collapsed - CART_KEY
    }
    // An emptied list goes back to preparing it.
    LaunchedEffect(totalCount == 0) {
        if (totalCount == 0) shopMode = false
    }
    val pendingNames = remember(groups) {
        groups.flatMap { it.items }.filter { !it.checked }.map { it.name.trim().lowercase() }.toSet()
    }
    fun toggleCollapsed(key: String) {
        collapsed = if (key in collapsed) collapsed - key else collapsed + key
    }

    var listening by remember { mutableStateOf(false) }
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val haptics = LocalHapticFeedback.current

    fun showMessage(message: String) {
        scope.launch { snackbarHostState.showSnackbar(message) }
    }

    /** An open sheet covers the snackbar, so a toast is used instead. */
    fun announce(message: String) {
        if (addSheetTab != null || showTemplates || editingTemplateId != null || productDetail != null) Toast.makeText(context, message, Toast.LENGTH_SHORT).show() else showMessage(message)
    }

    fun deleteWithUndo(item: ShoppingListItem) {
        viewModel.deleteItem(item) {
            scope.launch {
                val result = snackbarHostState.showSnackbar(L10n.str(R.string.item_removed), actionLabel = L10n.str(R.string.undo))
                if (result == SnackbarResult.ActionPerformed) viewModel.restoreItem(item)
            }
        }
    }

    /** Ticks or unticks; at the shop, a tick gives feedback and can be undone. */
    fun setChecked(item: ShoppingListItem, checked: Boolean) {
        viewModel.setChecked(item, checked)
        if (shopMode) {
            haptics.performHapticFeedback(if (checked) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
            if (checked) {
                scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val result = snackbarHostState.showSnackbar(L10n.str(R.string.x_to_trolley, item.name), actionLabel = L10n.str(R.string.undo), duration = SnackbarDuration.Short)
                    if (result == SnackbarResult.ActionPerformed) viewModel.setChecked(item, false)
                }
            }
        }
    }

    fun openAddSheet(tab: AddTab, query: String = "") {
        addSheetQuery = query
        addSheetTab = tab
    }

    DisposableEffect(Unit) { onDispose { recognizer?.destroy() } }

    /**
     * While the screen is visible, pull other people's changes every few seconds (the periodic
     * background sync runs every 15 minutes). Does nothing without a shared connection.
     */
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                viewModel.syncSharedListsOnce(context)
                delay(SHARED_SYNC_INTERVAL_MILLIS)
            }
        }
    }

    // Notices about items other people add to the shared list.
    LaunchedEffect(Unit) {
        viewModel.remoteAdditions.collect { message -> snackbarHostState.showSnackbar(message) }
    }

    // Text shared to Miga or the widget button (see ShoppingIntents).
    LaunchedEffect(intentEvent) {
        when (val event = intentEvent) {
            is ShoppingIntentEvent.SharedText -> {
                val entries = ShoppingEntryParser.parse(event.text)
                if (entries.isEmpty()) showMessage(L10n.str(R.string.no_items_were_recognised_shared)) else scannedEntries = entries
                ShoppingIntents.consume()
            }
            is ShoppingIntentEvent.Open -> {
                event.listUid?.let { viewModel.openListIfExists(it) }
                ShoppingIntents.consume()
            }
            ShoppingIntentEvent.QuickAdd -> {
                shopMode = false
                delay(200) // gives the add field time to be composed again
                bestEffort { quickAddFocus.requestFocus() }
                ShoppingIntents.consume() // last: consuming it earlier would cancel this coroutine (the key changes)
            }
            null -> Unit
        }
    }

    val typedEntry = remember(quickText) {
        if (quickText.isBlank() || quickText.any { it == ',' || it == ';' || it == '\n' }) null
        else ShoppingEntryParser.parse(quickText).firstOrNull()
    }
    val suggestions = remember(quickText, typedEntry, history, catalogNames) {
        if (typedEntry == null) emptyList() else ShoppingSuggestions.rank(typedEntry.name, history, catalogNames)
    }

    fun submitQuick() {
        if (viewModel.addEntries(quickText) > 0) quickText = ""
    }

    fun beginListening() {
        if (!SpeechDictation.isAvailable(context)) {
            showMessage(L10n.str(R.string.speech_recognition_isnt_available_device))
            return
        }
        recognizer?.destroy()
        listening = true
        recognizer = SpeechDictation.startListening(context, dictationLanguage) { result ->
            listening = false
            when (result) {
                is DictationResult.Success -> {
                    val count = viewModel.addEntries(result.text, splitOnY = true)
                    showMessage(if (count == 1) L10n.str(R.string.added_x, result.text) else L10n.str(R.string.added_x_items, count))
                }
                is DictationResult.Error -> showMessage(result.reason)
            }
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) beginListening() else showMessage(L10n.str(R.string.cant_dictate_without_microphone_permission))
    }

    fun onMicClick() {
        if (listening) {
            recognizer?.stopListening()
            return
        }
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (granted) beginListening() else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    val listQrLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val contents = result.contents
        if (contents != null) {
            val decoded = ShoppingListShareCodec.decode(contents)
            if (decoded == null) showMessage(L10n.str(R.string.qr_code_isnt_miga_list)) else scannedEntries = decoded
        }
    }

    val productScanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val contents = result.contents
        if (contents != null) viewModel.addScannedProduct(contents.trim()) { showMessage(it) }
    }

    fun launchProductScan() {
        productScanLauncher.launch(
            ScanOptions().apply {
                setDesiredBarcodeFormats(ScanOptions.PRODUCT_CODE_TYPES)
                setPrompt(L10n.str(R.string.point_product_barcode))
                setBeepEnabled(false)
                setOrientationLocked(false)
            }
        )
    }

    AdaptiveScaffold(
        contentWindowInsets = WindowInsets.safeDrawing.exclude(WindowInsets.navigationBars).exclude(WindowInsets.ime),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        maxContentWidth = GRID_CONTENT_WIDTH,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = {
                    Row(
                        modifier = Modifier.clip(MaterialTheme.shapes.medium).clickable(enabled = !listsPaneShown) { showLists = true }.padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                if (selectedListUid == DEFAULT_SHOPPING_LIST_UID) L10n.str(R.string.shopping_list_2) else currentListName,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (lists.size > 1) {
                                Text(
                                    if (selectedListUid == DEFAULT_SHOPPING_LIST_UID) currentListName else L10n.str(R.string.shopping_list_2),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (!listsPaneShown) Icon(Icons.Filled.ArrowDropDown, contentDescription = L10n.str(R.string.switch_list))
                    }
                },
                actions = {
                    GroupingButton(
                        grouping = grouping,
                        selectedStore = selectedStore,
                        stores = stores,
                        onSelectGrouping = { viewModel.selectGrouping(it) },
                        onSelectStore = { viewModel.selectStore(it) },
                        onManageStores = { showStores = true }
                    )
                    IconButton(onClick = { showMenu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = L10n.str(R.string.more_options)) }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(L10n.str(R.string.share_2)) },
                            leadingIcon = { Icon(Icons.Filled.Share, null) },
                            onClick = { showMenu = false; showShare = true }
                        )
                        DropdownMenuItem(
                            text = { Text(L10n.str(R.string.templates)) },
                            leadingIcon = { Icon(Icons.Filled.Bookmarks, null) },
                            onClick = { showMenu = false; showTemplates = true }
                        )
                        DropdownMenuItem(
                            text = { Text(L10n.str(R.string.supermarkets_2)) },
                            leadingIcon = { Icon(Icons.Filled.Store, null) },
                            onClick = { showMenu = false; showStores = true }
                        )
                        DropdownMenuItem(
                            text = { Text(if (imagesEnabled) L10n.str(R.string.hide_photos) else L10n.str(R.string.show_photos)) },
                            leadingIcon = { Icon(if (imagesEnabled) Icons.Filled.HideImage else Icons.Filled.Photo, null) },
                            onClick = { showMenu = false; viewModel.setImagesEnabled(!imagesEnabled) }
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text(L10n.str(R.string.clear_list), color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) },
                            enabled = totalCount > 0,
                            onClick = { showMenu = false; showClearAllConfirm = true }
                        )
                        // The main list cannot be deleted, only emptied.
                        if (selectedListUid != DEFAULT_SHOPPING_LIST_UID) {
                            DropdownMenuItem(
                                text = { Text(L10n.str(R.string.delete_list), color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                onClick = { showMenu = false; deletingCurrentList = true }
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            // At the shop: add without leaving and finish the shop.
            if (shopMode && totalCount > 0) {
                ShopBottomBar(
                    canFinish = sections.cart.isNotEmpty() || sections.missing.isNotEmpty(),
                    onAdd = { showQuickAdd = true },
                    onFinish = { showFinish = true }
                )
            }
        }
    ) { padding ->
        BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(padding)) {
            // On large screens the lists stay visible on the left instead of in a sheet.
            val listsBeside = maxWidth >= LISTS_PANE_MIN_WIDTH
            listsPaneShown = listsBeside
            Row(modifier = Modifier.fillMaxSize()) {
                if (listsBeside) {
                    ShoppingListsPanel(
                        lists = lists,
                        listCounts = listCounts,
                        selectedListUid = selectedListUid,
                        author = author,
                        onSelect = { viewModel.selectList(it) },
                        onCreate = { viewModel.createList(it) },
                        onRename = { uid, name -> viewModel.renameList(uid, name) },
                        onDelete = { viewModel.deleteList(it) },
                        onAuthorChange = { viewModel.setAuthor(it) },
                        modifier = Modifier.width(LISTS_PANE_WIDTH).fillMaxHeight()
                    )
                    VerticalDivider()
                }
                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    // Two ways to use the list: preparing it at home and ticking it off at the shop
                    // (bigger rows, tap to tick, screen kept on).
                    if (totalCount > 0) {
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                            SegmentedButton(
                                selected = !shopMode,
                                onClick = { shopMode = false },
                                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                                icon = { SegmentedButtonDefaults.Icon(active = !shopMode) { Icon(Icons.Filled.EditNote, null, modifier = Modifier.size(18.dp)) } }
                            ) { Text(L10n.str(R.string.list_mode)) }
                            SegmentedButton(
                                selected = shopMode,
                                onClick = { shopMode = true },
                                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                                icon = { SegmentedButtonDefaults.Icon(active = shopMode) { Icon(Icons.Filled.ShoppingCart, null, modifier = Modifier.size(18.dp)) } }
                            ) { Text(L10n.str(R.string.at_the_shop)) }
                        }
                    }
                    if (shopMode && totalCount > 0) {
                        ShopCounter(sections = sections, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                    }
                    if (!shopMode || totalCount == 0) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = quickText,
                                onValueChange = { quickText = it },
                                modifier = Modifier.weight(1f).focusRequester(quickAddFocus),
                                placeholder = { Text(L10n.str(R.string.add_2_kg_tomatoes_milk)) },
                                // Several items at once: separated by commas, or pasted one per line.
                                maxLines = 4,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { submitQuick() }),
                                trailingIcon = {
                                    if (quickText.isBlank()) {
                                        Row {
                                            IconButton(onClick = { onMicClick() }) {
                                                Icon(
                                                    imageVector = if (listening) Icons.Filled.Stop else Icons.Filled.Mic,
                                                    contentDescription = if (listening) L10n.str(R.string.stop_listening) else L10n.str(R.string.dictate_items),
                                                    tint = if (listening) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            IconButton(onClick = { launchProductScan() }) {
                                                Icon(Icons.Filled.QrCodeScanner, contentDescription = L10n.str(R.string.scan_product_barcode))
                                            }
                                        }
                                    } else {
                                        IconButton(onClick = { submitQuick() }) {
                                            Icon(Icons.Filled.AddCircle, contentDescription = L10n.str(R.string.add_list), tint = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            FilledTonalIconButton(onClick = { openAddSheet(AddTab.CATALOG) }, modifier = Modifier.size(52.dp)) {
                                Icon(Icons.Filled.GridView, contentDescription = L10n.str(R.string.explore_catalogue_open_food_facts))
                            }
                        }

                        if (quickText.isBlank()) {
                            QuickPicks(
                                usualItems = usualItems,
                                templates = templates,
                                onAddUsual = { viewModel.addSuggestion(it, null) },
                                onApplyTemplate = { template ->
                                    viewModel.applyTemplate(template)
                                    announce(L10n.str(R.string.added_x_items_x, template.items.size, template.name))
                                }
                            )
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 16.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                suggestions.forEach { suggestion ->
                                    SuggestionChip(
                                        onClick = {
                                            viewModel.addSuggestion(suggestion, typedEntry)
                                            quickText = ""
                                        },
                                        label = { Text(suggestion.name) }
                                    )
                                }
                                AssistChip(
                                    onClick = { openAddSheet(AddTab.PRODUCTS, typedEntry?.name ?: quickText.trim()) },
                                    label = { Text(L10n.str(R.string.search_product)) },
                                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                )
                            }
                        }
                    }

                    if (!shopMode && totalCount > 0) {
                        Text(
                            text = L10n.str(R.string.x_buy_x_trolley, sections.pendingCount + sections.missing.size, sections.cart.size),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp)
                        )
                    }

                    if (totalCount == 0) {
                        EmptyShoppingList(
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            onCatalog = { openAddSheet(AddTab.CATALOG) },
                            onTemplates = { showTemplates = true },
                            onSearch = { openAddSheet(AddTab.PRODUCTS) },
                            onScan = { launchProductScan() }
                        )
                    } else {
                        val missingIds = remember(sections) { sections.missing.mapTo(HashSet()) { it.id } }
                        fun rowFor(shoppingItem: ShoppingListItem): @Composable () -> Unit = {
                            ShoppingListRow(
                                item = shoppingItem,
                                shopMode = shopMode,
                                showImage = imagesEnabled,
                                note = authorNote(shoppingItem, author),
                                onOpenProduct = if (shoppingItem.productInfo != null) ({ productDetail = shoppingItem }) else null,
                                onEdit = { editingItem = shoppingItem },
                                onCheckedChange = { setChecked(shoppingItem, it) },
                                onDelete = { deleteWithUndo(shoppingItem) },
                                missing = shoppingItem.id in missingIds,
                                onMissingChange = if (shopMode && !shoppingItem.checked) ({ viewModel.setMissing(shoppingItem, it) }) else null
                            )
                        }
                        ShoppingItemsList(
                            sections = sections,
                            collapsed = collapsed,
                            onToggleCollapsed = { toggleCollapsed(it) },
                            // At the shop the trolley is emptied with "Finish shopping".
                            onClearCart = if (shopMode) null else ({ viewModel.clearChecked() }),
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            row = { rowFor(it)() }
                        )
                    }
                }
            }
        }
    }

    addSheetTab?.let { tab ->
        ShoppingAddSheet(
            viewModel = viewModel,
            initialTab = tab,
            initialQuery = addSheetQuery,
            pendingNames = pendingNames,
            onMessage = { announce(it) },
            onSaveToTemplate = { templateTarget = it },
            onDismiss = {
                addSheetTab = null
                viewModel.clearSearch()
            }
        )
    }

    if (showTemplates) {
        ShoppingTemplatesSheet(
            templates = templates,
            listIsEmpty = totalCount == 0,
            onApply = { template ->
                viewModel.applyTemplate(template)
                announce(L10n.str(R.string.added_x_items_x, template.items.size, template.name))
            },
            onEdit = { id -> showTemplates = false; editingTemplateId = id },
            onNew = { showNewTemplate = true },
            onSaveList = { showSaveTemplate = true },
            onDismiss = { showTemplates = false }
        )
    }

    editingItem?.let { item ->
        ShoppingItemEditorSheet(
            item = item,
            aisles = categoryNames,
            onSave = { name, quantity, unit, aisle ->
                viewModel.updateItem(item.id, name, quantity, unit, aisle)
                editingItem = null
            },
            onDelete = {
                editingItem = null
                deleteWithUndo(item)
            },
            onDismiss = { editingItem = null }
        )
    }

    editingTemplateId?.let { id ->
        val template = templates.firstOrNull { it.id == id }
        if (template != null) {
            TemplateEditorSheet(
                viewModel = viewModel,
                template = template,
                onMessage = { announce(it) },
                onDismiss = { editingTemplateId = null }
            )
        }
    }

    templateTarget?.let { item ->
        TemplatePickerDialog(
            item = item,
            templates = templates,
            onPick = { template ->
                viewModel.addToTemplate(template.id, item)
                templateTarget = null
                announce(L10n.str(R.string.saved_x, template.name))
            },
            onCreate = { name ->
                viewModel.createTemplate(name, item)
                templateTarget = null
                announce(L10n.str(R.string.template_x_created_x, name, item.name))
            },
            onDismiss = { templateTarget = null }
        )
    }

    if (showNewTemplate) {
        NameDialog(
            title = L10n.str(R.string.new_template),
            placeholder = L10n.str(R.string.e_g_weekly_shop),
            confirmLabel = L10n.str(R.string.create),
            supporting = L10n.str(R.string.then_add_open_food_facts),
            onConfirm = { name ->
                showNewTemplate = false
                viewModel.createTemplate(name) { id ->
                    showTemplates = false
                    editingTemplateId = id
                }
            },
            onDismiss = { showNewTemplate = false }
        )
    }

    if (showSaveTemplate) {
        NameDialog(
            title = L10n.str(R.string.save_template),
            placeholder = L10n.str(R.string.e_g_weekly_shop),
            confirmLabel = L10n.str(R.string.save),
            supporting = L10n.str(R.string.x_items_list_their_photos, totalCount),
            onConfirm = { name ->
                viewModel.saveTemplate(name)
                showSaveTemplate = false
                announce(L10n.str(R.string.template_x_saved, name))
            },
            onDismiss = { showSaveTemplate = false }
        )
    }

    productDetail?.let { item ->
        val info = item.productInfo
        if (info != null) {
            ProductDetailSheet(
                name = item.name,
                imageUrl = item.imageUrl,
                info = info,
                onDismiss = { productDetail = null },
                actions = {
                    OutlinedButton(onClick = { templateTarget = item.toTemplateItem() }) {
                        ButtonContent(Icons.Filled.BookmarkAdd, L10n.str(R.string.save_template_2))
                    }
                }
            )
        }
    }

    if (showLists) {
        ShoppingListsSheet(
            lists = lists,
            listCounts = listCounts,
            selectedListUid = selectedListUid,
            author = author,
            onSelect = { viewModel.selectList(it); showLists = false },
            onCreate = { viewModel.createList(it); showLists = false },
            onRename = { uid, name -> viewModel.renameList(uid, name) },
            onDelete = { viewModel.deleteList(it) },
            onAuthorChange = { viewModel.setAuthor(it) },
            onDismiss = { showLists = false }
        )
    }

    if (showShare) {
        ShareListDialog(
            onSendText = { viewModel.share(context) },
            onShowQr = {
                val pending = viewModel.pendingEntries()
                if (pending.isEmpty()) showMessage(L10n.str(R.string.there_no_items_share)) else qrShareEntries = pending
            },
            onScanQr = {
                listQrLauncher.launch(
                    ScanOptions().apply {
                        setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                        setPrompt(L10n.str(R.string.point_miga_list_qr_code))
                        setBeepEnabled(false)
                        setOrientationLocked(false)
                    }
                )
            },
            onDismiss = { showShare = false }
        )
    }

    if (showStores) {
        StoresDialog(
            stores = stores,
            onEdit = { editingStore = it },
            onDelete = { viewModel.deleteStore(it.id) },
            onDismiss = { showStores = false }
        )
    }

    editingStore?.let { store ->
        StoreEditorSheet(
            store = store,
            categoryNames = categoryNames,
            onSave = { saved ->
                viewModel.saveStore(saved, select = true)
                editingStore = null
            },
            onDismiss = { editingStore = null }
        )
    }

    if (deletingCurrentList) {
        AlertDialog(
            onDismissRequest = { deletingCurrentList = false },
            title = { Text(L10n.str(R.string.delete_list)) },
            text = { Text(L10n.str(R.string.delete_x_items, currentListName)) },
            confirmButton = {
                TextButton(onClick = {
                    deletingCurrentList = false
                    viewModel.deleteList(selectedListUid)
                }) { Text(L10n.str(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deletingCurrentList = false }) { Text(L10n.str(R.string.cancel)) } }
        )
    }

    if (showClearAllConfirm) {
        AlertDialog(
            onDismissRequest = { showClearAllConfirm = false },
            title = { Text(L10n.str(R.string.clear_list)) },
            text = { Text(L10n.str(R.string.sure_want_delete_items_x, currentListName)) },
            confirmButton = {
                TextButton(onClick = {
                    showClearAllConfirm = false
                    viewModel.clearAll()
                }) { Text(L10n.str(R.string.clear_2), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showClearAllConfirm = false }) { Text(L10n.str(R.string.cancel)) } }
        )
    }

    if (showQuickAdd) {
        QuickAddSheet(
            listName = currentListName,
            usualItems = usualItems,
            onAdd = { entries ->
                viewModel.addParsedEntries(entries)
                showQuickAdd = false
                showMessage(if (entries.size == 1) L10n.str(R.string.added_x, entries.single().name) else L10n.str(R.string.added_x_items, entries.size))
            },
            onDismiss = { showQuickAdd = false }
        )
    }

    if (showFinish) {
        FinishShoppingDialog(
            cartCount = sections.cart.size,
            missingCount = sections.missing.size,
            onFinish = {
                showFinish = false
                viewModel.finishShopping()
                shopMode = false
                showMessage(L10n.str(R.string.shopping_finished))
            },
            onDismiss = { showFinish = false }
        )
    }

    qrShareEntries?.let { entries -> ListQrDialog(entries, onDismiss = { qrShareEntries = null }) }

    scannedEntries?.let { entries ->
        ReceivedListDialog(
            entries = entries,
            onAdd = {
                viewModel.addParsedEntries(entries)
                scannedEntries = null
            },
            onDismiss = { scannedEntries = null }
        )
    }
}

