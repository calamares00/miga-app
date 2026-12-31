package org.calamares.miga.ui.online

import org.calamares.miga.AppLocale
import org.calamares.miga.data.sync.OnlineBookPrefs

import androidx.compose.material3.AlertDialog

import androidx.compose.material3.HorizontalDivider

import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore

import androidx.compose.material.icons.filled.RemoveCircleOutline

import androidx.compose.material.icons.filled.Cloud

import androidx.compose.material.icons.filled.CloudDownload

import androidx.compose.material.icons.filled.MoreVert

import android.text.format.Formatter

import android.widget.Toast

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.data.allergens.Allergen
import org.calamares.miga.data.model.Difficulty
import org.calamares.miga.data.model.HealthColorLevel
import org.calamares.miga.data.model.displayCategoryName
import org.calamares.miga.data.model.formatDuration
import org.calamares.miga.data.sync.OnlineFacetCountDto
import org.calamares.miga.data.sync.OnlineQuery
import org.calamares.miga.data.sync.OnlineRecipeSummaryDto
import org.calamares.miga.data.sync.OnlineSort
import org.calamares.miga.ui.list.CategoryHeader
import org.calamares.miga.ui.list.GroupByCategoryItem
import org.calamares.miga.data.sync.SyncClient
import org.calamares.miga.data.sync.toSummary
import org.calamares.miga.ui.components.AdaptiveScaffold
import org.calamares.miga.ui.components.EmptyState
import org.calamares.miga.ui.components.RecipeCard

/** Times offered by the "Time" chip, in minutes (preparation plus cooking). */
private val TIME_OPTIONS = listOf(15, 30, 45, 60, 90, 120)

/**
 * An online book: its recipes listed from the server as the user scrolls, with a search field
 * and filter chips whose counts come from the server (see [OnlineBookViewModel]). The cards are
 * the same as in a downloaded book.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnlineBookScreen(
    viewModel: OnlineBookViewModel,
    onBack: () -> Unit,
    onRecipeClick: (uid: String) -> Unit,
    onManageServerBooks: (connectionId: Long) -> Unit = {}
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val collapsed by viewModel.collapsed.collectAsStateWithLifecycle()
    val sections = remember(state, collapsed) { state.sections(collapsed) }
    val text by viewModel.text.collectAsStateWithLifecycle()
    val marks by viewModel.marks.collectAsStateWithLifecycle()
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val healthPrefs by viewModel.healthPrefs.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val headers = remember(connection) { connection?.let { SyncClient.photoHeaders(it) }.orEmpty() }
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    var showMenu by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    // Explained once: what "Online" means next to "On the phone".
    var explained by remember { mutableStateOf(OnlineBookPrefs.explained(context)) }
    val book = state.book
    // What downloading it takes, as the last sync saw the server's books.
    val downloadBytes = remember(book) {
        book?.syncConnectionId?.let { id -> OnlineBookPrefs.catalog(context, id).firstOrNull { it.uid == book.uid }?.bytes }
    }

    // Near the end of the list, the next page is asked for.
    val nearEnd by remember { derivedStateOf { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index?.let { it >= listState.layoutInfo.totalItemsCount - 8 } == true } }
    // Again after each load if the end is still in sight, but not after one that failed ("Retry").
    LaunchedEffect(listState) { snapshotFlow { nearEnd && !state.loading && !state.loadingMore && state.error == null }.collect { if (it) viewModel.loadMore() } }
    // A new search starts at the top.
    LaunchedEffect(state.query, state.onlyFavorites) { listState.scrollToItem(0) }

    AdaptiveScaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = {
                    Column {
                        Text(state.book?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(
                                L10n.str(R.string.online_book),
                                state.total?.let { L10n.plural(R.plurals.x_recipes_count, it) }
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = L10n.str(R.string.back)) } },
                actions = {
                    if (busy) CircularProgressIndicator(Modifier.padding(end = 8.dp).size(24.dp), strokeWidth = 2.dp)
                    Box {
                        IconButton(onClick = { showMenu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = L10n.str(R.string.more_options)) }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            GroupByCategoryItem(state.query.byCategory) { showMenu = false; viewModel.setByCategory(it) }
                            if (state.canCollapse && state.categories.size > 1) {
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
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        downloadBytes?.takeIf { it > 0 }?.let { L10n.str(R.string.download_to_phone_x, Formatter.formatShortFileSize(context, it)) }
                                            ?: L10n.str(R.string.download_to_phone)
                                    )
                                },
                                leadingIcon = { Icon(Icons.Filled.CloudDownload, contentDescription = null) },
                                enabled = !busy && book != null,
                                onClick = {
                                    showMenu = false
                                    viewModel.download(context) { message, done ->
                                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                        if (done) onBack()
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(L10n.str(R.string.remove_from_my_books)) },
                                leadingIcon = { Icon(Icons.Filled.RemoveCircleOutline, contentDescription = null) },
                                enabled = !busy && book != null,
                                onClick = { showMenu = false; confirmRemove = true }
                            )
                            book?.syncConnectionId?.let { connectionId ->
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(L10n.str(R.string.manage_server_books)) },
                                    leadingIcon = { Icon(Icons.Filled.Tune, contentDescription = null) },
                                    onClick = { showMenu = false; onManageServerBooks(connectionId) }
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (!explained) {
                OnlineExplanationCard(
                    readOnly = book?.readOnly == true,
                    onDownload = {
                        viewModel.download(context) { message, done ->
                            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                            if (done) onBack()
                        }
                    }.takeIf { !busy },
                    onDismiss = { OnlineBookPrefs.markExplained(context); explained = true }
                )
            }
            OutlinedTextField(
                value = text,
                onValueChange = viewModel::setText,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                placeholder = { Text(L10n.str(R.string.search_recipes_ingredients)) },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = {
                    if (text.isNotEmpty()) IconButton(onClick = { viewModel.setText("") }) { Icon(Icons.Filled.Clear, L10n.str(R.string.clear_filters)) }
                },
                singleLine = true
            )
            FilterRow(state, viewModel)

            if (state.error != null || state.offline) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.CloudOff, null, Modifier.size(20.dp))
                        Text(
                            when {
                                state.error == OnlineBookViewModel.NOT_FOUND -> L10n.str(R.string.online_book_gone)
                                state.offline -> L10n.str(R.string.online_offline_notice)
                                else -> L10n.str(R.string.online_error_notice, state.error.orEmpty())
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                        )
                        if (state.error != OnlineBookViewModel.NOT_FOUND) TextButton(onClick = viewModel::reload) { Text(L10n.str(R.string.retry)) }
                    }
                }
            }

            when {
                state.loading && state.rows.isEmpty() && !state.grouped -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                state.rows.isEmpty() && !state.grouped -> EmptyState(
                    icon = Icons.Outlined.SearchOff,
                    title = L10n.str(if (state.onlyFavorites) R.string.online_no_favorites else R.string.no_results),
                    body = if (state.onlyFavorites) "" else L10n.str(R.string.no_recipes_match_search_filters),
                    modifier = Modifier.fillMaxSize()
                )
                else -> LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    fun recipes(rows: List<OnlineRecipeSummaryDto>) = items(rows, key = { it.uid }) { row ->
                        val favourite = marks[row.uid]?.isFavorite == true
                        val url = viewModel.thumbnailUrl(row)
                        val model = remember(url, headers) {
                            url?.let {
                                ImageRequest.Builder(context).data(it)
                                    .httpHeaders(NetworkHeaders.Builder().apply { headers.forEach { (key, value) -> set(key, value) } }.build())
                                    .build()
                            }
                        }
                        RecipeCard(
                            recipe = row.toSummary(url, favourite, viewModel.warnAbout(healthPrefs)),
                            compact = false,
                            selectionMode = false,
                            isSelected = false,
                            onClick = { onRecipeClick(row.uid) },
                            onLongClick = { onRecipeClick(row.uid) },
                            onToggleFavorite = { viewModel.toggleFavorite(row) },
                            photoModel = model
                        )
                    }
                    if (state.grouped) sections.forEach { section ->
                        item(key = "category_${section.category.key}") {
                            CategoryHeader(
                                name = displayCategoryName(section.category.key),
                                count = section.category.count,
                                collapsed = section.collapsed,
                                enabled = state.canCollapse,
                                onToggle = { viewModel.toggleCategory(section.category) }
                            )
                        }
                        recipes(section.rows)
                    } else recipes(state.rows)
                    if (state.loadingMore) {
                        item(key = "more") {
                            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp)) }
                        }
                    }
                    item(key = "end") { Spacer(Modifier.padding(24.dp)) }
                }
            }
        }
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text(L10n.str(R.string.remove_from_my_books)) },
            text = { Text(L10n.str(R.string.online_remove_body, book?.name.orEmpty())) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    viewModel.removeFromLibrary { message ->
                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                        onBack()
                    }
                }) { Text(L10n.str(R.string.remove_from_my_books)) }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text(L10n.str(R.string.cancel)) } }
        )
    }
}

/** Favourites, then category, time, difficulty, health and allergens, as a book's filters. */
@Composable
private fun FilterRow(state: OnlineBookUiState, viewModel: OnlineBookViewModel) {
    val query = state.query
    val facets = state.facets
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FilterChip(
            selected = state.onlyFavorites,
            onClick = { viewModel.setOnlyFavorites(!state.onlyFavorites) },
            label = { Text(L10n.str(R.string.favourites)) },
            leadingIcon = if (state.onlyFavorites) ({ Icon(Icons.Filled.Favorite, null, Modifier.size(18.dp)) }) else null
        )
        if (state.canSort) {
            SortChip(query.sort) { sort -> viewModel.setQuery(query.copy(sort = sort)) }
        }
        if (!state.onlyFavorites && !state.offline) {
            MenuChip(
                label = L10n.str(R.string.category),
                selectedCount = query.categories.size,
                options = facets?.categories.orEmpty().map { facet ->
                    Option(facet.value.orEmpty(), facet.value?.let(::displayCategoryName) ?: L10n.str(R.string.uncategorized), facet.count)
                },
                selected = query.categories,
                onToggle = { value -> viewModel.setQuery(query.copy(categories = query.categories.toggle(value))) }
            )
            MenuChip(
                label = query.maxMinutes?.let { L10n.str(R.string.online_time_up_to, formatDuration(it)) } ?: L10n.str(R.string.online_filter_time),
                selectedCount = if (query.maxMinutes != null) 1 else 0,
                options = TIME_OPTIONS.map { Option(it.toString(), L10n.str(R.string.online_time_up_to, formatDuration(it)), null) },
                selected = setOfNotNull(query.maxMinutes?.toString()),
                onToggle = { value ->
                    val minutes = value.toInt()
                    viewModel.setQuery(query.copy(maxMinutes = if (query.maxMinutes == minutes) null else minutes))
                }
            )
            MenuChip(
                label = L10n.str(R.string.difficulty),
                selectedCount = query.difficulties.size,
                options = Difficulty.entries.map { level -> Option(level.name, level.label, facets?.difficulties.countOf(level.name)) },
                selected = query.difficulties,
                onToggle = { value -> viewModel.setQuery(query.copy(difficulties = query.difficulties.toggle(value))) }
            )
            MenuChip(
                label = L10n.str(R.string.online_filter_health),
                selectedCount = query.health.size,
                options = HealthColorLevel.entries.map { level ->
                    val label = when (level) {
                        HealthColorLevel.GREEN -> L10n.str(R.string.healthy)
                        HealthColorLevel.YELLOW -> L10n.str(R.string.moderate)
                        HealthColorLevel.RED -> L10n.str(R.string.not_very_healthy)
                    }
                    Option(level.name, label, facets?.healthColors.countOf(level.name))
                },
                selected = query.health,
                onToggle = { value -> viewModel.setQuery(query.copy(health = query.health.toggle(value))) }
            )
            MenuChip(
                label = L10n.str(R.string.allergens_menu),
                selectedCount = query.without.size,
                options = Allergen.entries.map { allergen ->
                    Option(allergen.name, L10n.str(R.string.online_without_x, allergen.label.lowercase(AppLocale.locale())), facets?.freeOf.countOf(allergen.name))
                },
                selected = query.without,
                onToggle = { value -> viewModel.setQuery(query.copy(without = query.without.toggle(value))) }
            )
            if (query.hasFilters) {
                TextButton(onClick = viewModel::clearFilters) { Text(L10n.str(R.string.clear_filters)) }
            }
        }
    }
}

/** The order of the list: by name or by a date, the newest first. */
@Composable
private fun SortChip(sort: OnlineSort, onSort: (OnlineSort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = sort != OnlineSort.NAME,
            onClick = { open = true },
            label = { Text(sort.label) },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.Sort, L10n.str(R.string.content_sort), Modifier.size(18.dp)) }
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            OnlineSort.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    leadingIcon = { if (option == sort) Icon(Icons.Filled.Check, null) else Spacer(Modifier.size(24.dp)) },
                    onClick = { open = false; if (option != sort) onSort(option) }
                )
            }
        }
    }
}

private val OnlineSort.label: String
    get() = L10n.str(
        when (this) {
            OnlineSort.NAME -> R.string.name_z
            OnlineSort.CREATED -> R.string.sort_added
            OnlineSort.PUBLISHED -> R.string.sort_published
            OnlineSort.EDITED -> R.string.sort_edited
        }
    )

private data class Option(val value: String, val label: String, val count: Int?)

private fun Set<String>.toggle(value: String): Set<String> = if (value in this) this - value else this + value

private fun List<OnlineFacetCountDto>?.countOf(value: String): Int? = this?.firstOrNull { it.value == value }?.count ?: this?.let { 0 }

/** A chip that opens a menu of values to tick, each with how many recipes it matches. */
@Composable
private fun MenuChip(label: String, selectedCount: Int, options: List<Option>, selected: Set<String>, onToggle: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = selectedCount > 0,
            onClick = { open = true },
            label = { Text(if (selectedCount > 1) "$label · $selectedCount" else label) },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null, Modifier.size(18.dp)) }
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.count?.let { "${option.label} ($it)" } ?: option.label) },
                    leadingIcon = { if (option.value in selected) Icon(Icons.Filled.Check, null) else Spacer(Modifier.size(24.dp)) },
                    onClick = { onToggle(option.value) }
                )
            }
        }
    }
}

/**
 * First time an online book opens: what "Online" means next to "On the phone". Closed for good
 * with "Got it" (see OnlineBookPrefs.explained).
 */
@Composable
private fun OnlineExplanationCard(readOnly: Boolean, onDownload: (() -> Unit)?, onDismiss: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.Cloud, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(L10n.str(R.string.online_explain_title), style = MaterialTheme.typography.titleSmall)
            }
            Text(
                L10n.str(R.string.online_explain_body) + if (readOnly) "\n" + L10n.str(R.string.read_only_book_notice) + "." else "",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 6.dp)
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (onDownload != null) TextButton(onClick = onDownload) { Text(L10n.str(R.string.download_to_phone)) }
                TextButton(onClick = onDismiss) { Text(L10n.str(R.string.close)) }
            }
        }
    }
}
