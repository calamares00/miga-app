package org.calamares.miga.ui.packs

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Storefront
import org.calamares.miga.ui.components.EmptyState
import org.calamares.miga.ui.components.AdaptiveScaffold
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.data.remote.statsKey
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import org.calamares.miga.ui.components.ButtonContent
import androidx.compose.material3.FilledTonalButton
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.FilterChip
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage

/**
 * Packs of the catalogue grouped by series: the largest series first, packs without one last, by
 * name inside each series.
 */
private fun groupBySeries(items: List<PackListItem>): List<Pair<String?, List<PackListItem>>> =
    items.groupBy { it.entry.series?.takeIf { series -> series.isNotBlank() } }
        .entries
        .sortedWith(compareBy({ it.key == null }, { -it.value.size }, { it.key?.lowercase() }))
        .map { (series, group) -> series to group.sortedBy { it.entry.name.lowercase() } }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PacksCatalogScreen(
    viewModel: PacksCatalogViewModel,
    onBack: () -> Unit,
    onPackClick: (String) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val selecting by viewModel.selecting.collectAsStateWithLifecycle()
    val selected by viewModel.selected.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val collapsed by viewModel.collapsedSeries.collectAsStateWithLifecycle()
    val statusFilter by viewModel.statusFilter.collectAsStateWithLifecycle()
    val installStats by viewModel.installStats.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var confirmUninstall by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val items = (uiState as? CatalogUiState.Loaded)?.items.orEmpty()
    val searched = items.filter {
        query.isBlank() ||
            it.entry.name.contains(query, ignoreCase = true) ||
            it.entry.description.contains(query, ignoreCase = true) ||
            it.entry.author.contains(query, ignoreCase = true) ||
            it.entry.series.orEmpty().contains(query, ignoreCase = true)
    }
    val filtered = searched.filter { it.matches(statusFilter) }
    // Of the page on screen, for "fold or unfold all"; each page groups its own list.
    val seriesGroups = groupBySeries(filtered.filter { !it.hasUpdate })
    // While searching every series is open: a match must never hide inside a folded one.
    val isCollapsed = { series: String? -> query.isBlank() && series.orEmpty() in collapsed }
    val selectedItems = items.filter { it.entry.id in selected }
    val toInstall = selectedItems.count { it.canInstall }
    val toUninstall = selectedItems.count { it.isInstalled }
    val busy = progress != null
    val filterPager = rememberPagerState(initialPage = statusFilter.ordinal) { PackStatusFilter.entries.size }
    LaunchedEffect(filterPager) {
        snapshotFlow { filterPager.settledPage }.collect { page -> viewModel.setStatusFilter(PackStatusFilter.entries[page]) }
    }
    LaunchedEffect(statusFilter) {
        if (filterPager.settledPage != statusFilter.ordinal) filterPager.animateScrollToPage(statusFilter.ordinal)
    }

    BackHandler(enabled = selecting && !busy) { viewModel.clearSelection() }

    LaunchedEffect(message) {
        message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.dismissMessage()
        }
    }

    AdaptiveScaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (selecting) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    title = { Text(L10n.plural(R.plurals.n_selected, selected.size)) },
                    navigationIcon = {
                        IconButton(onClick = { viewModel.clearSelection() }, enabled = !busy) {
                            Icon(Icons.Filled.Close, contentDescription = L10n.str(R.string.cancel))
                        }
                    },
                    actions = {
                        IconButton(onClick = { viewModel.selectAll(filtered.map { it.entry.id }) }, enabled = !busy) {
                            Icon(Icons.Filled.SelectAll, contentDescription = L10n.str(R.string.select_all))
                        }
                    }
                )
            } else {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    title = { Text(L10n.str(R.string.pack_catalogue)) },
                    navigationIcon = {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = L10n.str(R.string.back)) }
                    },
                    actions = {
                        if (seriesGroups.size > 1 && query.isBlank()) {
                            val allCollapsed = seriesGroups.all { (series, _) -> series.orEmpty() in collapsed }
                            IconButton(onClick = { viewModel.setAllSeriesCollapsed(seriesGroups.map { it.first.orEmpty() }, !allCollapsed) }) {
                                Icon(
                                    if (allCollapsed) Icons.Filled.UnfoldMore else Icons.Filled.UnfoldLess,
                                    contentDescription = L10n.str(if (allCollapsed) R.string.expand_all else R.string.collapse_all)
                                )
                            }
                        }
                        if (items.isNotEmpty()) {
                            IconButton(onClick = { viewModel.startSelection() }) {
                                Icon(Icons.Filled.Checklist, contentDescription = L10n.str(R.string.select_packs))
                            }
                        }
                    }
                )
            }
        },
        bottomBar = {
            if (selecting) {
                Surface(tonalElevation = 3.dp) {
                    Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
                        progress?.let { batch ->
                            Text(
                                L10n.str(
                                    if (batch.uninstalling) R.string.uninstalling_x_of_x else R.string.installing_x_of_x,
                                    batch.done + 1, batch.total
                                ),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            LinearProgressIndicator(
                                progress = { batch.done.toFloat() / batch.total },
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton(
                                onClick = { confirmUninstall = true },
                                enabled = toUninstall > 0 && !busy,
                                modifier = Modifier.weight(1f)
                            ) { Text(L10n.str(R.string.uninstall_x, toUninstall)) }
                            Button(
                                onClick = { viewModel.installSelected(context) },
                                enabled = toInstall > 0 && !busy,
                                modifier = Modifier.weight(1f)
                            ) { Text(L10n.str(R.string.install_x, toInstall)) }
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                placeholder = { Text(L10n.str(R.string.search_packs)) },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true
            )
            if (items.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PackStatusFilter.entries.forEach { option ->
                        val name = L10n.str(
                            when (option) {
                                PackStatusFilter.ALL -> R.string.packs_filter_all
                                PackStatusFilter.INSTALLED -> R.string.packs_filter_installed
                                PackStatusFilter.NOT_INSTALLED -> R.string.packs_filter_not_installed
                            }
                        )
                        FilterChip(
                            selected = option == statusFilter,
                            onClick = { viewModel.setStatusFilter(option) },
                            label = { Text("$name (${searched.count { it.matches(option) }})") }
                        )
                    }
                }
            }

            when (val state = uiState) {
                is CatalogUiState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is CatalogUiState.Error -> {
                    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                state.reason,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                            OutlinedButton(onClick = { viewModel.refresh() }, modifier = Modifier.padding(top = 16.dp)) {
                                Text(L10n.str(R.string.retry))
                            }
                        }
                    }
                }
                is CatalogUiState.Loaded -> {
                    // One page per filter, as in the library: a horizontal swipe moves to the next or
                    // previous one, and at the first and last the list only stretches.
                    HorizontalPager(
                        state = filterPager,
                        userScrollEnabled = !selecting,
                        verticalAlignment = Alignment.Top,
                        key = { page -> PackStatusFilter.entries[page].name },
                        modifier = Modifier.fillMaxSize()
                    ) { page ->
                        val pageFilter = PackStatusFilter.entries[page]
                        val pageFiltered = searched.filter { it.matches(pageFilter) }
                        val pageGroups = groupBySeries(pageFiltered.filter { !it.hasUpdate })
                        if (pageFiltered.isEmpty()) {
                            EmptyState(
                                icon = if (state.items.isEmpty()) Icons.Filled.Storefront else Icons.Filled.SearchOff,
                                title = L10n.str(if (state.items.isEmpty()) R.string.no_packs_title else R.string.no_results),
                                body = if (state.items.isEmpty()) L10n.str(R.string.no_packs_have_been_published) else L10n.str(R.string.no_packs_match_search),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                if (query.isNotBlank()) OutlinedButton(onClick = { query = "" }) { Text(L10n.str(R.string.clear_search)) }
                            }
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                // Packs with a newer version first, so they are seen and updated at once.
                                val updates = pageFiltered.filter { it.hasUpdate }.sortedBy { it.entry.name.lowercase() }
                                if (updates.isNotEmpty()) {
                                    item(key = "updates", contentType = "header") {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                                            Text(
                                                L10n.str(R.string.pack_updates_x, updates.size),
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (!selecting) {
                                                FilledTonalButton(onClick = { viewModel.updateAll(context) }, enabled = !busy) {
                                                    ButtonContent(Icons.Filled.SystemUpdate, L10n.str(R.string.update_all))
                                                }
                                            }
                                        }
                                    }
                                    items(updates, key = { "update/" + it.entry.id }) { item ->
                                        PackListCard(
                                            item = item,
                                            installs = installsLabel(installStats[item.entry.statsKey]),
                                            selecting = selecting,
                                            selected = item.entry.id in selected,
                                            onClick = {
                                                when {
                                                    busy -> Unit
                                                    selecting -> viewModel.toggleSelection(item.entry.id)
                                                    else -> onPackClick(item.entry.id)
                                                }
                                            },
                                            onLongClick = { if (!busy) viewModel.startSelection(item.entry.id) }
                                        )
                                    }
                                }
                                pageGroups.forEach { (series, group) ->
                                    val folded = isCollapsed(series)
                                    item(key = "series/${series.orEmpty()}", contentType = "header") {
                                        SeriesHeader(
                                            title = series ?: L10n.str(R.string.books_group_other_packs),
                                            count = group.size,
                                            collapsed = folded,
                                            // Folding is pointless while searching, where every series is open.
                                            onToggle = if (query.isBlank()) ({ viewModel.toggleSeries(series.orEmpty()) }) else null
                                        )
                                    }
                                    if (!folded) items(group, key = { it.entry.id }) { item ->
                                        PackListCard(
                                            item = item,
                                            installs = installsLabel(installStats[item.entry.statsKey]),
                                            selecting = selecting,
                                            selected = item.entry.id in selected,
                                            onClick = {
                                                when {
                                                    busy -> Unit
                                                    selecting -> viewModel.toggleSelection(item.entry.id)
                                                    else -> onPackClick(item.entry.id)
                                                }
                                            },
                                            onLongClick = { if (!busy) viewModel.startSelection(item.entry.id) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmUninstall) {
        AlertDialog(
            onDismissRequest = { confirmUninstall = false },
            title = { Text(L10n.str(R.string.uninstall_x_packs, toUninstall)) },
            text = { Text(L10n.str(R.string.uninstall_packs_explanation)) },
            confirmButton = {
                TextButton(onClick = { confirmUninstall = false; viewModel.uninstallSelected() }) {
                    Text(L10n.str(R.string.uninstall), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmUninstall = false }) { Text(L10n.str(R.string.cancel)) }
            }
        )
    }
}

/** Title of a series with its number of packs; tapping it folds or unfolds the series. */
@Composable
private fun SeriesHeader(title: String, count: Int, collapsed: Boolean, onToggle: (() -> Unit)?) {
    val state = L10n.str(if (collapsed) R.string.collapsed else R.string.expanded)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .clip(RoundedCornerShape(8.dp))
            .then(
                if (onToggle != null) Modifier.clickable(onClickLabel = L10n.str(if (collapsed) R.string.expand_x else R.string.collapse_x, title)) { onToggle() }
                else Modifier
            )
            .semantics { stateDescription = state }
            .padding(vertical = 4.dp)
    ) {
        Text(
            "$title ($count)",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f)
        )
        if (onToggle != null) {
            Icon(
                if (collapsed) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PackListCard(
    item: PackListItem,
    installs: String?,
    selecting: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    // A selected card is painted with primaryContainer, which in the dark themes is the bright
    // accent: every text and control on it takes onPrimaryContainer, never the surface colours.
    val colors = MaterialTheme.colorScheme
    val content = if (selected) colors.onPrimaryContainer else colors.onSurface
    val secondary = if (selected) colors.onPrimaryContainer.copy(alpha = 0.78f) else colors.onSurfaceVariant
    val chipColors = AssistChipDefaults.assistChipColors(labelColor = content, leadingIconContentColor = content)
    val chipBorder = AssistChipDefaults.assistChipBorder(enabled = true, borderColor = if (selected) secondary else colors.outlineVariant)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) colors.primaryContainer else colors.surface,
            contentColor = content
        )
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = if (selecting) Alignment.CenterVertically else Alignment.Top
        ) {
            if (selecting) {
                // The whole card toggles the selection; the checkbox only shows it.
                Checkbox(
                    checked = selected,
                    onCheckedChange = null,
                    colors = CheckboxDefaults.colors(checkedColor = colors.onPrimaryContainer, checkmarkColor = colors.primaryContainer)
                )
            }
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                if (item.entry.coverImageUrl != null) {
                    AsyncImage(
                        model = item.entry.coverImageUrl,
                        contentDescription = item.entry.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.MenuBook,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                // Two lines: with one, a long last word ("Cocina fusión: italoestadounidense") moved to a
                // second line that was not drawn and the title was cut to its first words.
                Text(text = item.entry.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    text = listOfNotNull(L10n.str(R.string.x_x_recipes, item.entry.author, item.entry.recipeCount), installs).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = secondary
                )
                if (item.entry.description.isNotBlank()) {
                    Text(
                        text = item.entry.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = secondary,
                        maxLines = 2
                    )
                }
                if (item.hasUpdate) {
                    AssistChip(
                        onClick = onClick,
                        label = { Text(L10n.str(R.string.update_available)) },
                        colors = chipColors,
                        border = chipBorder,
                        leadingIcon = { Icon(Icons.Filled.SystemUpdate, null, modifier = Modifier.size(16.dp)) }
                    )
                } else if (item.isInstalled) {
                    AssistChip(
                        onClick = onClick,
                        label = { Text(L10n.str(R.string.installed)) },
                        colors = chipColors,
                        border = chipBorder,
                        leadingIcon = { Icon(Icons.Filled.CloudDone, null, modifier = Modifier.size(16.dp)) }
                    )
                }
            }
        }
    }
}
