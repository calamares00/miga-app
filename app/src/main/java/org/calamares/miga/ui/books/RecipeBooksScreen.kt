package org.calamares.miga.ui.books

import androidx.compose.runtime.saveable.rememberSaveable

import androidx.compose.runtime.produceState

import android.text.format.Formatter

import androidx.compose.material.icons.filled.Tune

import androidx.compose.material.icons.filled.Cloud

import androidx.compose.material.icons.filled.CloudDownload

import org.calamares.miga.android.BuildConfig
import org.calamares.miga.bestEffort
import org.calamares.miga.ui.components.openWebLink
import androidx.compose.material.icons.filled.Celebration
import org.calamares.miga.data.update.TesterThanks
import org.calamares.miga.ui.components.rememberCopyToClipboard
import org.calamares.miga.ui.components.UndoDeletionSnackbar
import org.calamares.miga.ui.components.ShareSheet
import org.calamares.miga.data.export.ShareAction
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.MoreVert
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Checkbox
import kotlinx.coroutines.flow.filterNotNull
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Share
import org.calamares.miga.data.share.BookFileIntents
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import org.calamares.miga.L10n
import org.calamares.miga.R
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Button
import org.calamares.miga.ui.components.AdaptiveScaffold
import org.calamares.miga.ui.components.GRID_CONTENT_WIDTH
import org.calamares.miga.ui.components.EmptyState
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.foundation.text.selection.SelectionContainer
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import org.calamares.miga.data.update.UpdateSource
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.calamares.miga.data.model.RecipeListViewMode
import org.calamares.miga.ui.StartupGate
import androidx.compose.material.icons.outlined.Lightbulb
import org.calamares.miga.data.tips.CookingTips
import org.calamares.miga.data.tips.tipOfTheDay
import org.calamares.miga.ui.tips.TipOfTheDayCard
import org.calamares.miga.data.update.WhatsNew

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun RecipeBooksScreen(
    viewModel: RecipeBooksViewModel,
    onBookClick: (Long) -> Unit,
    onAddBookClick: () -> Unit,
    onEditBookClick: (Long) -> Unit,
    onExplorePacks: () -> Unit = {},
    onOpenIdeas: () -> Unit = {},
    onOpenSync: () -> Unit = {},
    onOpenTips: (String?) -> Unit = {},
    onManageServerBooks: (connectionId: Long) -> Unit = {}
) {
    val loadedBooks by viewModel.books.collectAsStateWithLifecycle()
    val books = loadedBooks.orEmpty()
    LaunchedEffect(loadedBooks != null) {
        if (loadedBooks != null) StartupGate.contentReady()
    }
    val aiReady by viewModel.aiReady.collectAsStateWithLifecycle()
    // Shown by the app over any screen (see WhatsNew); the notices here wait for it.
    val changelogAnnouncement by WhatsNew.pending.collectAsStateWithLifecycle()
    val crashReport by viewModel.crashReport.collectAsStateWithLifecycle()
    val testerThanks by viewModel.testerThanks.collectAsStateWithLifecycle()
    val availableUpdate by viewModel.availableUpdate.collectAsStateWithLifecycle()
    val packUpdates by viewModel.packUpdates.collectAsStateWithLifecycle()
    val updatingPacks by viewModel.updatingPacks.collectAsStateWithLifecycle()
    val viewMode by viewModel.viewMode.collectAsStateWithLifecycle()
    val grouped by viewModel.grouped.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val connectionNames by viewModel.connectionNames.collectAsStateWithLifecycle()
    val tipOfTheDayVisible by viewModel.tipOfTheDayVisible.collectAsStateWithLifecycle()
    var showViewModeMenu by remember { mutableStateOf(false) }
    val selectedIds by viewModel.selectedBookIds.collectAsStateWithLifecycle()
    val selectionMode = selectedIds.isNotEmpty()
    val selectedBooks = books.filter { it.id in selectedIds }
    var showSelectionMenu by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showShareSheet by remember { mutableStateOf(false) }
    BackHandler(enabled = selectionMode) { viewModel.clearSelection() }
    val haptics = LocalHapticFeedback.current
    val labels = BookSectionLabels(
        myBooks = L10n.str(R.string.books_group_mine),
        server = L10n.str(R.string.books_group_server),
        packs = L10n.str(R.string.books_group_packs),
        otherPacks = L10n.str(R.string.books_group_other_packs)
    )
    val sections = remember(books, filter, grouped, connectionNames, labels) {
        bookSections(books, filter, grouped, connectionNames, labels)
    }
    val context = LocalContext.current
    val copyToClipboard = rememberCopyToClipboard()
    val availableServerBooks by remember(viewModel) { viewModel.availableServerBooks(context) }.collectAsStateWithLifecycle(emptyList())
    val busyServerBooks by viewModel.busyServerBooks.collectAsStateWithLifecycle()
    val personPrompt by remember(viewModel) { viewModel.personPrompt(context) }.collectAsStateWithLifecycle(null)
    var availableExpanded by rememberSaveable { mutableStateOf(false) }
    var addingServerBook by remember { mutableStateOf<AvailableServerBook?>(null) }
    // The connection a "Manage" link opens: the only one, or the subgroup's.
    fun manageTarget(section: BookSection): Long? = when {
        section.key == "server" -> section.books.firstOrNull()?.syncConnectionId
        section.key.startsWith("server/") -> section.key.removePrefix("server/").toLongOrNull()
        else -> null
    }

    LaunchedEffect(Unit) {
        viewModel.syncAllOnOpen(context)
        viewModel.checkForUpdate(context)
        viewModel.checkTesterThanks(context)
        viewModel.checkPackUpdates()
    }

    // The server filter is always offered: without a connection it explains what a server is for.
    val hasServer = connectionNames.isNotEmpty()

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val syncing by viewModel.syncing.collectAsStateWithLifecycle()
    val syncMessage by viewModel.syncMessage.collectAsStateWithLifecycle()
    val incomingBook by viewModel.incomingBook.collectAsStateWithLifecycle()
    val incomingRecipe by viewModel.incomingRecipe.collectAsStateWithLifecycle()
    val importingBook by viewModel.importingBook.collectAsStateWithLifecycle()
    val downloadingBook by viewModel.downloadingBook.collectAsStateWithLifecycle()
    // Only the visible Miga takes the file: opening it from WhatsApp starts a second Miga in
    // WhatsApp's task, and the one left in the background must not take it and ask there, unseen.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            BookFileIntents.event.filterNotNull().collect { viewModel.onIncomingFile(context, it) }
        }
    }
    val snackbarHostState = remember { SnackbarHostState() }
    UndoDeletionSnackbar(snackbarHostState)
    LaunchedEffect(syncMessage) {
        syncMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.dismissSyncMessage()
        }
    }

    // One page per filter, so a horizontal swipe moves to the next or previous one. At the first
    // and last filter the list stretches (the usual end-of-list effect) instead of wrapping round.
    val filterPager = rememberPagerState(initialPage = filter.ordinal) { BookFilter.entries.size }
    LaunchedEffect(filterPager) {
        snapshotFlow { filterPager.settledPage }.collect { page -> viewModel.setFilter(BookFilter.entries[page]) }
    }
    LaunchedEffect(filter) {
        if (filterPager.settledPage != filter.ordinal) filterPager.animateScrollToPage(filter.ordinal)
    }

    AdaptiveScaffold(
        maxContentWidth = GRID_CONTENT_WIDTH,
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets.safeDrawing.exclude(WindowInsets.navigationBars).exclude(WindowInsets.ime),
        topBar = {
            if (selectionMode) {
                // The same bar as for recipes: edit (one), share, delete, and the rest under "More".
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    title = { Text(selectedBooksText(selectedIds.size), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        IconButton(onClick = viewModel::clearSelection) {
                            Icon(Icons.Filled.Close, contentDescription = L10n.str(R.string.cancel_selection))
                        }
                    },
                    actions = {
                        val single = selectedBooks.singleOrNull()
                        // Packs and online books are the catalogue's or the server's: not edited here.
                        if (single != null && single.acceptsRecipes) {
                            IconButton(onClick = { viewModel.clearSelection(); onEditBookClick(single.id) }) {
                                Icon(Icons.Filled.Edit, contentDescription = L10n.str(R.string.edit_book))
                            }
                        }
                        // Packs are not sent: whoever receives them can install them from the catalogue.
                        if (selectedBooks.all { it.canBeShared }) {
                            IconButton(onClick = { showShareSheet = true }) {
                                Icon(Icons.Filled.Share, contentDescription = L10n.str(R.string.share))
                            }
                        }
                        IconButton(onClick = { showDeleteConfirm = true }) {
                            Icon(Icons.Filled.Delete, contentDescription = L10n.str(if (selectedBooks.all { it.isPack }) R.string.uninstall else R.string.delete_2))
                        }
                        Box {
                            IconButton(onClick = { showSelectionMenu = true }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = L10n.str(R.string.more_actions))
                            }
                            DropdownMenu(expanded = showSelectionMenu, onDismissRequest = { showSelectionMenu = false }) {
                                val allPinned = selectedBooks.all { it.isPinned }
                                DropdownMenuItem(
                                    text = { Text(L10n.str(if (allPinned) R.string.unpin_book else R.string.pin_book)) },
                                    leadingIcon = { Icon(if (allPinned) Icons.Outlined.PushPin else Icons.Filled.PushPin, contentDescription = null) },
                                    onClick = { showSelectionMenu = false; viewModel.togglePinnedSelected() }
                                )
                                // A server book: where it lives (on the phone or online) and the server's books.
                                val serverBook = single?.takeIf { it.isSynced }
                                if (serverBook != null) {
                                    HorizontalDivider()
                                    if (serverBook.isOnline) {
                                        DropdownMenuItem(
                                            text = { Text(L10n.str(R.string.download_to_phone)) },
                                            leadingIcon = { Icon(Icons.Filled.CloudDownload, contentDescription = null) },
                                            onClick = { showSelectionMenu = false; viewModel.downloadServerBook(context, serverBook.id) }
                                        )
                                    } else {
                                        val bytes by produceState<Long?>(null, serverBook.id) { value = viewModel.localBytes(serverBook.id) }
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    bytes?.takeIf { it > 0 }?.let { L10n.str(R.string.keep_online_frees_x, Formatter.formatShortFileSize(context, it)) }
                                                        ?: L10n.str(R.string.keep_online)
                                                )
                                            },
                                            leadingIcon = { Icon(Icons.Filled.Cloud, contentDescription = null) },
                                            onClick = { showSelectionMenu = false; viewModel.keepServerBookOnline(context, serverBook.id) }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text(L10n.str(R.string.manage_server_books)) },
                                        leadingIcon = { Icon(Icons.Filled.Tune, contentDescription = null) },
                                        onClick = {
                                            showSelectionMenu = false
                                            viewModel.clearSelection()
                                            serverBook.syncConnectionId?.let(onManageServerBooks)
                                        }
                                    )
                                    HorizontalDivider()
                                }
                                val shownIds = sections.flatMap { section -> section.books.map { it.id } }
                                if (!selectedIds.containsAll(shownIds)) {
                                    DropdownMenuItem(
                                        text = { Text(L10n.str(R.string.select_all_books)) },
                                        leadingIcon = { Icon(Icons.Filled.SelectAll, contentDescription = null) },
                                        onClick = { showSelectionMenu = false; viewModel.selectBooks(shownIds) }
                                    )
                                }
                            }
                        }
                    }
                )
            } else TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surface
                ),
                scrollBehavior = scrollBehavior,
                title = { Text(L10n.str(R.string.my_books)) },
                actions = {
                    IconButton(onClick = { onOpenTips(null) }) {
                        Icon(Icons.Outlined.Lightbulb, contentDescription = L10n.str(R.string.cooking_tips))
                    }
                    if (aiReady) {
                        IconButton(onClick = onOpenIdeas) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = L10n.str(R.string.ideas), tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Box {
                        IconButton(onClick = { showViewModeMenu = true }) {
                            Icon(bookViewModeIcon(viewMode), contentDescription = L10n.str(R.string.view_x, viewMode.label))
                        }
                        DropdownMenu(expanded = showViewModeMenu, onDismissRequest = { showViewModeMenu = false }) {
                            RecipeListViewMode.entries.forEach { mode ->
                                DropdownMenuItem(
                                    text = { Text(mode.label) },
                                    leadingIcon = { Icon(bookViewModeIcon(mode), contentDescription = null) },
                                    onClick = { showViewModeMenu = false; viewModel.setViewMode(mode) }
                                )
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(L10n.str(R.string.group_books)) },
                                leadingIcon = { Icon(Icons.Filled.Category, contentDescription = null) },
                                trailingIcon = { Checkbox(checked = grouped, onCheckedChange = null) },
                                onClick = { showViewModeMenu = false; viewModel.setGrouped(!grouped) }
                            )
                        }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            // The button follows the filter: packs come from the catalogue and server books from a sync.
            // An empty filter already shows its own button in the message; a second one would repeat it.
            val filterEmpty = loadedBooks != null && books.isNotEmpty() && sections.isEmpty()
            when {
                selectionMode -> Unit
                filterEmpty && filter != BookFilter.SERVER -> Unit
                filter == BookFilter.SERVER && !hasServer -> Unit
                filter == BookFilter.PACKS -> ExtendedFloatingActionButton(
                    onClick = onExplorePacks,
                    icon = { Icon(Icons.Filled.Add, null) },
                    text = { Text(L10n.str(R.string.add_pack)) }
                )
                filter == BookFilter.SERVER -> ExtendedFloatingActionButton(
                    onClick = { viewModel.syncNow(context) },
                    icon = {
                        if (syncing) CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Filled.Sync, null)
                    },
                    text = { Text(L10n.str(if (syncing) R.string.syncing_now else R.string.sync_books)) }
                )
                else -> ExtendedFloatingActionButton(
                    onClick = onAddBookClick,
                    icon = { Icon(Icons.Filled.Add, null) },
                    text = { Text(L10n.str(R.string.new_book)) }
                )
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (loadedBooks == null) {
                // Still loading (usually behind the splash screen): nothing rather than "no books".
                Spacer(modifier = Modifier.weight(1f))
            } else if (books.isEmpty()) {
                EmptyState(
                    icon = Icons.AutoMirrored.Outlined.MenuBook,
                    title = L10n.str(R.string.start_recipe_book),
                    body = L10n.str(R.string.create_book_each_person_theme),
                    modifier = Modifier.fillMaxSize().weight(1f)
                ) {
                    Button(onClick = onAddBookClick) { Text(L10n.str(R.string.create_my_first_book)) }
                    OutlinedButton(onClick = onExplorePacks) { Text(L10n.str(R.string.explore_recipe_packs)) }
                }
            } else {
                if (tipOfTheDayVisible && !selectionMode) {
                    val dayTip = remember { tipOfTheDay(CookingTips.all(context)) }
                    dayTip?.let { tip ->
                        TipOfTheDayCard(
                            tip = tip,
                            onOpen = { onOpenTips(tip.id) },
                            onHide = viewModel::hideTipOfTheDay,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                        )
                    }
                }
                BookFilterChips(filter, books, onSelect = viewModel::setFilter)
                if (updatingPacks) LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                HorizontalPager(
                    state = filterPager,
                    // While choosing books a swipe would change what "select all" means.
                    userScrollEnabled = !selectionMode,
                    verticalAlignment = Alignment.Top,
                    key = { page -> BookFilter.entries[page].name },
                    modifier = Modifier.weight(1f)
                ) { page ->
                    val pageFilter = BookFilter.entries[page]
                    // Each page lists its own filter; a page left behind is dropped, so coming back
                    // to a filter always starts from the top.
                    val pageSections = remember(books, pageFilter, grouped, connectionNames, labels) {
                        bookSections(books, pageFilter, grouped, connectionNames, labels)
                    }
                    // Server books this phone does not have, under the list (all books and server books).
                    val pageAvailable = if (pageFilter == BookFilter.ALL || pageFilter == BookFilter.SERVER) availableServerBooks else emptyList()
                    val availableManage = pageAvailable.map { it.connectionId }.distinct().singleOrNull()
                    val showServerNames = pageAvailable.map { it.connectionId }.distinct().size > 1
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (pageSections.isEmpty() && pageAvailable.isEmpty()) {
                            FilterEmptyState(
                                pageFilter,
                                hasServer = hasServer,
                                onExplorePacks = onExplorePacks,
                                onAddBookClick = onAddBookClick,
                                onOpenSync = onOpenSync,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else if (viewMode == RecipeListViewMode.GRID) {
                            LazyVerticalGrid(
                                state = rememberLazyGridState(),
                                columns = GridCells.Adaptive(150.dp),
                                // Bottom padding so the "New book" button does not cover the last row.
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                pageSections.forEach { section ->
                                    section.title?.let { title ->
                                        item(key = "header/${section.key}", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                                            val target = manageTarget(section)
                                            SectionHeader(title, section.level, L10n.str(R.string.manage).takeIf { target != null }, target?.let { { onManageServerBooks(it) } })
                                        }
                                    }
                                    items(section.books, key = { it.id }) { book ->
                                        RecipeBookCard(
                                            book = book,
                                            selectionMode = selectionMode,
                                            isSelected = book.id in selectedIds,
                                            onClick = { if (selectionMode) viewModel.toggleSelection(book.id) else onBookClick(book.id) },
                                            onLongClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                if (selectionMode) viewModel.toggleSelection(book.id) else viewModel.startSelection(book.id)
                                            },
                                            // Pinning moves the book to the top; animate it instead of jumping.
                                            modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)
                                        )
                                    }
                                }
                                if (pageAvailable.isNotEmpty()) {
                                    item(key = "available", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                                        AvailableServerBooksHeader(pageAvailable.size, availableExpanded, { availableExpanded = !availableExpanded }, availableManage?.let { { onManageServerBooks(it) } })
                                    }
                                    if (availableExpanded) {
                                        items(pageAvailable, key = { "available/${it.connectionId}/${it.dto.uid}" }, span = { GridItemSpan(maxLineSpan) }) { book ->
                                            AvailableServerBookRow(book, showServerNames, book.dto.uid in busyServerBooks, onAdd = { addingServerBook = book })
                                        }
                                    }
                                }
                            }
                        } else {
                            LazyColumn(
                                state = rememberLazyListState(),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                pageSections.forEach { section ->
                                    section.title?.let { title ->
                                        item(key = "header/${section.key}", contentType = "header") {
                                            val target = manageTarget(section)
                                            SectionHeader(title, section.level, L10n.str(R.string.manage).takeIf { target != null }, target?.let { { onManageServerBooks(it) } })
                                        }
                                    }
                                    items(section.books, key = { it.id }) { book ->
                                        RecipeBookRow(
                                            book = book,
                                            compact = viewMode == RecipeListViewMode.COMPACT,
                                            selectionMode = selectionMode,
                                            isSelected = book.id in selectedIds,
                                            onClick = { if (selectionMode) viewModel.toggleSelection(book.id) else onBookClick(book.id) },
                                            onLongClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                if (selectionMode) viewModel.toggleSelection(book.id) else viewModel.startSelection(book.id)
                                            },
                                            modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)
                                        )
                                    }
                                }
                                if (pageAvailable.isNotEmpty()) {
                                    item(key = "available", contentType = "header") {
                                        AvailableServerBooksHeader(pageAvailable.size, availableExpanded, { availableExpanded = !availableExpanded }, availableManage?.let { { onManageServerBooks(it) } })
                                    }
                                    if (availableExpanded) {
                                        items(pageAvailable, key = { "available/${it.connectionId}/${it.dto.uid}" }) { book ->
                                            AvailableServerBookRow(book, showServerNames, book.dto.uid in busyServerBooks, onAdd = { addingServerBook = book })
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    addingServerBook?.let { book ->
        AddServerBookDialog(
            book,
            onAdd = { online -> addingServerBook = null; viewModel.addServerBook(context, book, online) },
            onDismiss = { addingServerBook = null }
        )
    }

    // Once per server with people (miga-server 1.12.0), after the notices of the app itself.
    personPrompt?.takeIf { changelogAnnouncement == null && incomingBook == null && incomingRecipe == null }?.let { connection ->
        PersonNameDialog(
            serverLabel = connection.label,
            onSave = { name -> viewModel.savePersonName(context, connection, name) },
            onSkip = { viewModel.skipPersonName(context, connection) }
        )
    }

    incomingBook?.let { prompt ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissIncomingBook() },
            icon = { Icon(Icons.Filled.FileDownload, contentDescription = null) },
            title = {
                Text(
                    if (prompt.bookNames.size > 1) L10n.plural(R.plurals.import_books_x, prompt.bookNames.size)
                    else L10n.str(R.string.import_book_x, prompt.bookName)
                )
            },
            text = {
                Text(
                    // Several books: their names first, one per line.
                    prompt.bookNames.takeIf { it.size > 1 }?.joinToString("\n", postfix = "\n\n") { "• $it" }.orEmpty() +
                    listOfNotNull(
                        sharedByLine(prompt.sharedBy, prompt.sharedAt),
                        L10n.plural(R.plurals.x_recipes_count, prompt.recipeCount)
                    ).joinToString(" · ") + "\n\n" +
                        L10n.str(if (prompt.alreadyHere) R.string.shared_book_update_explanation else R.string.shared_book_new_explanation)
                )
            },
            confirmButton = { TextButton(onClick = { viewModel.importIncomingBook(context) }) { Text(L10n.str(R.string.import_action)) } },
            dismissButton = { TextButton(onClick = { viewModel.dismissIncomingBook() }) { Text(L10n.str(R.string.cancel)) } }
        )
    }
    incomingRecipe?.let { prompt ->
        SharedRecipeDialog(
            prompt = prompt,
            books = books.filter { it.acceptsRecipes },
            onImport = viewModel::importIncomingRecipe,
            onDismiss = viewModel::dismissIncomingRecipe
        )
    }
    if (importingBook || downloadingBook) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(L10n.str(if (downloadingBook) R.string.downloading_book else R.string.importing_book)) },
            text = { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) },
            confirmButton = {}
        )
    }

    if (showDeleteConfirm && selectedBooks.isNotEmpty()) {
        val packs = selectedBooks.count { it.isPack }
        val synced = selectedBooks.count { !it.isPack && it.isSynced }
        val own = selectedBooks.size - packs
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = {
                Text(
                    when {
                        own == 0 && packs == 1 -> L10n.str(R.string.uninstall_pack)
                        own == 0 -> L10n.plural(R.plurals.uninstall_packs_title_x, packs)
                        selectedBooks.size == 1 -> L10n.str(R.string.delete_book_title_x, selectedBooks.single().name)
                        else -> L10n.plural(R.plurals.delete_books_title_x, selectedBooks.size)
                    }
                )
            },
            text = {
                Text(
                    listOfNotNull(
                        L10n.str(R.string.delete_books_body).takeIf { own > synced },
                        // Synced books only leave this device: the server and the other devices keep them.
                        L10n.str(R.string.delete_synced_books_body).takeIf { synced > 0 },
                        if (packs == 1 && own == 0) L10n.str(R.string.sure_want_uninstall_x_recipes, selectedBooks.single().name)
                        else L10n.str(R.string.uninstall_packs_body).takeIf { packs > 0 }
                    ).joinToString("\n\n")
                )
            },
            confirmButton = {
                TextButton(onClick = { showDeleteConfirm = false; viewModel.deleteSelected() }) {
                    Text(L10n.str(if (own == 0) R.string.uninstall else R.string.delete_2), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text(L10n.str(R.string.cancel)) }
            }
        )
    }

    if (showShareSheet && selectedBooks.isNotEmpty()) {
        ShareSheet(
            title = selectedBooks.singleOrNull()?.name ?: L10n.plural(R.plurals.n_books, selectedBooks.size),
            // Several books go together in one file or link; a PDF or a copy is of one book.
            actions = if (selectedBooks.size == 1) listOf(ShareAction.SEND_FILE, ShareAction.LINK, ShareAction.PDF, ShareAction.SAVE_COPY)
            else listOf(ShareAction.SEND_FILE, ShareAction.LINK),
            onAction = { action -> viewModel.shareSelectedAs(context, action) },
            onDismiss = { showShareSheet = false }
        )
    }

    // Pack updates: after the other start-up notices, never on top of them.
    packUpdates.takeIf { it.isNotEmpty() && changelogAnnouncement == null && crashReport == null && availableUpdate == null }?.let { updates ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissPackUpdates() },
            icon = { Icon(Icons.Filled.SystemUpdate, contentDescription = null) },
            title = { Text(L10n.str(R.string.pack_updates_found_title)) },
            text = { Text(L10n.plural(R.plurals.pack_updates_found_x, updates.size, updates.size, updates.joinToString(", ") { it.name })) },
            confirmButton = {
                TextButton(onClick = {
                    Toast.makeText(context, L10n.plural(R.plurals.updating_packs_x, updates.size), Toast.LENGTH_SHORT).show()
                    viewModel.installPackUpdates(context) { message -> Toast.makeText(context, message, Toast.LENGTH_LONG).show() }
                }) { Text(L10n.str(R.string.update)) }
            },
            dismissButton = { TextButton(onClick = { viewModel.dismissPackUpdates() }) { Text(L10n.str(R.string.not_now)) } }
        )
    }

    // After "What's new" and the crash report, never on top of them.
    val startUpdate = UpdateSource.rememberUpdateAction()
    availableUpdate?.takeIf { changelogAnnouncement == null && crashReport == null }?.let { update ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissUpdate(forever = false) },
            icon = { Icon(Icons.Filled.SystemUpdate, contentDescription = null) },
            title = { Text(L10n.str(R.string.new_version_available)) },
            text = {
                Text(
                    update.versionName?.let { L10n.str(R.string.miga_x_available_github, it, BuildConfig.VERSION_NAME) }
                        ?: L10n.str(R.string.miga_update_available_play, BuildConfig.VERSION_NAME)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.dismissUpdate(forever = false)
                    startUpdate(update)
                }) { Text(L10n.str(R.string.update)) }
            },
            dismissButton = { TextButton(onClick = { viewModel.dismissUpdate(forever = true) }) { Text(L10n.str(R.string.not_now)) } }
        )
    }

    // The beta testers' thank-you, after any other announcement.
    testerThanks?.takeIf { changelogAnnouncement == null && crashReport == null && availableUpdate == null }?.let { index ->
        val (title, body) = TesterThanks.MESSAGES[index]
        AlertDialog(
            onDismissRequest = { viewModel.answerTesterThanks(leave = false, chose = false) },
            icon = { Icon(Icons.Filled.Celebration, contentDescription = null) },
            title = { Text(L10n.str(title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(L10n.str(body))
                    Text(L10n.str(R.string.tester_thanks_how), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.answerTesterThanks(leave = true, chose = true)
                    openWebLink(context, TesterThanks.LEAVE_BETA_URL)
                }) { Text(L10n.str(R.string.tester_thanks_leave)) }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.answerTesterThanks(leave = false, chose = true) }) { Text(L10n.str(R.string.tester_thanks_stay)) }
            }
        )
    }

    crashReport?.let { report ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissCrashReport() },
            title = { Text(L10n.str(R.string.app_closed_unexpectedly)) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        L10n.str(R.string.what_was_saved_last_crash),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    SelectionContainer {
                        Text(report, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, L10n.str(R.string.crash_report_miga))
                        putExtra(Intent.EXTRA_TEXT, report)
                    }
                    bestEffort { context.startActivity(Intent.createChooser(intent, L10n.str(R.string.share_report))) }
                }) { Text(L10n.str(R.string.share)) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { copyToClipboard(report) }) { Text(L10n.str(R.string.copy)) }
                    TextButton(onClick = { viewModel.dismissCrashReport() }) { Text(L10n.str(R.string.discard)) }
                }
            }
        )
    }
}

