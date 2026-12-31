package org.calamares.miga.ui.shoppinglist

import org.calamares.miga.ui.components.keepScrollInSheet
import org.calamares.miga.data.model.displayCategoryName
import org.calamares.miga.ui.components.ButtonContent
import org.calamares.miga.L10n
import org.calamares.miga.R
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.calamares.miga.data.model.IngredientCatalogItem
import org.calamares.miga.data.model.ShoppingVisuals
import org.calamares.miga.data.model.TemplateItem
import org.calamares.miga.data.model.UNCATEGORIZED_INGREDIENT_LABEL
import org.calamares.miga.data.remote.ScannedProduct
import org.calamares.miga.ui.components.sheetContentHeight

/**
 * Tabs of the "Add" sheet: everything other than typing, dictating or scanning lives here instead
 * of in menus.
 */
enum class AddTab(val title: String) {
    CATALOG(L10n.str(R.string.catalogue)),
    PRODUCTS(L10n.str(R.string.products))
}

/**
 * Sheet for adding items beyond the quick field: the tappable catalogue by aisle (with search)
 * and the Open Food Facts search (with "save to template"). Templates have their own sheet
 * ([ShoppingTemplatesSheet]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShoppingAddSheet(
    viewModel: ShoppingListViewModel,
    initialTab: AddTab,
    initialQuery: String,
    pendingNames: Set<String>,
    onMessage: (String) -> Unit,
    onSaveToTemplate: (TemplateItem) -> Unit,
    onDismiss: () -> Unit
) {
    var tab by remember { mutableStateOf(initialTab) }
    val catalog by viewModel.catalog.collectAsStateWithLifecycle()

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.keepScrollInSheet()) {
            Column(modifier = Modifier.height(sheetContentHeight(0.92f))) {
                SecondaryTabRow(selectedTabIndex = tab.ordinal, containerColor = Color.Transparent) {
                    AddTab.entries.forEach { entry ->
                        Tab(selected = tab == entry, onClick = { tab = entry }, text = { Text(entry.title, maxLines = 1) })
                    }
                }
                Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp)) {
                    when (tab) {
                        AddTab.CATALOG -> CatalogContent(
                            catalog = catalog,
                            pendingNames = pendingNames,
                            onToggle = { viewModel.toggleCatalogItem(it) }
                        )
                        AddTab.PRODUCTS -> Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                            ProductSearchContent(
                                viewModel = viewModel,
                                initialQuery = initialQuery,
                                addDescription = L10n.str(R.string.add_list),
                                onAdd = { product ->
                                    viewModel.addSearchedProduct(product)
                                    onMessage(L10n.str(R.string.added_x, product.name))
                                },
                                onSaveToTemplate = { product -> onSaveToTemplate(product.toTemplateItem()) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogContent(
    catalog: List<IngredientCatalogItem>,
    pendingNames: Set<String>,
    onToggle: (String) -> Unit
) {
    val byCategory = remember(catalog) {
        catalog.groupBy { it.categoryName ?: UNCATEGORIZED_INGREDIENT_LABEL }
            .mapValues { (_, items) -> items.map { it.name }.sortedBy { it.lowercase() } }
    }
    val categories = remember(byCategory) {
        byCategory.keys.sortedWith(compareBy({ it == UNCATEGORIZED_INGREDIENT_LABEL || it == "Otros" || it == "Other" }, { it.lowercase() }))
    }
    var selected by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    val current = selected?.takeIf { it in byCategory } ?: categories.firstOrNull()
    // While searching, matches from every aisle replace the aisle tabs.
    val matches = remember(catalog, query) {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) emptyList()
        else catalog.filter { needle in it.name.lowercase() }
            .sortedWith(compareBy({ !it.name.lowercase().startsWith(needle) }, { it.name.lowercase() }))
            .map { it.name to (it.categoryName ?: UNCATEGORIZED_INGREDIENT_LABEL) }
    }

    @Composable
    fun CatalogTile(name: String, category: String) {
        val inList = name.trim().lowercase() in pendingNames
        val accent = Color(ShoppingVisuals.categoryStyle(category).argb)
        Column(
            modifier = Modifier
                .clip(MaterialTheme.shapes.medium)
                .clickable { onToggle(name) }
                .padding(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = if (inList) 0.35f else 0.14f))
                    .then(if (inList) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier),
                contentAlignment = Alignment.Center
            ) {
                Text(ShoppingVisuals.itemEmoji(name, category), fontSize = 26.sp)
            }
            Text(
                text = name,
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text(L10n.str(R.string.search_catalogue)) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, contentDescription = L10n.str(R.string.clear_search)) }
                }
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
        )
        Text(
            L10n.str(R.string.tap_add_remove_list),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        )
        if (query.isNotBlank()) {
            if (matches.isEmpty()) {
                Text(
                    L10n.str(R.string.nothing_found_catalogue),
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(84.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    gridItems(matches, key = { it.first }) { (name, category) -> CatalogTile(name, category) }
                }
            }
            return@Column
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            categories.forEach { category ->
                FilterChip(
                    selected = category == current,
                    onClick = { selected = category },
                    label = { Text("${ShoppingVisuals.categoryStyle(category).emoji} ${displayCategoryName(category)}") }
                )
            }
        }
        if (current == null) {
            Text(
                L10n.str(R.string.ingredient_catalogue_empty),
                modifier = Modifier.padding(16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(84.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                gridItems(byCategory.getValue(current), key = { it }) { name -> CatalogTile(name, current) }
            }
        }
    }
}

/**
 * Open Food Facts search by name. Tapping a result opens its product sheet; the (+) button adds it
 * ([onAdd]) and the bookmark saves it to a template ([onSaveToTemplate], when offered).
 */
@Composable
fun ProductSearchContent(
    viewModel: ShoppingListViewModel,
    initialQuery: String,
    addDescription: String,
    onAdd: (ScannedProduct) -> Unit,
    onSaveToTemplate: ((ScannedProduct) -> Unit)?
) {
    val state by viewModel.searchState.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf(initialQuery) }
    var spainOnly by remember { mutableStateOf(true) }
    var addedBarcodes by remember { mutableStateOf(setOf<String>()) }
    var detail by remember { mutableStateOf<ScannedProduct?>(null) }

    fun add(product: ScannedProduct) {
        onAdd(product)
        addedBarcodes = addedBarcodes + product.barcode
    }

    LaunchedEffect(Unit) {
        if (initialQuery.trim().length >= 2) viewModel.searchProducts(initialQuery, spainOnly)
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(L10n.str(R.string.search_open_food_facts_milk)) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { viewModel.searchProducts(query, spainOnly) })
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(
                selected = spainOnly,
                onClick = { spainOnly = !spainOnly; if (query.trim().length >= 2) viewModel.searchProducts(query, spainOnly) },
                label = { Text(L10n.str(R.string.spain_only)) }
            )
            if (query.trim().length >= 2) {
                AssistChip(onClick = { viewModel.searchProducts(query, spainOnly) }, label = { Text(L10n.str(R.string.search)) })
            }
        }
        when (val current = state) {
            ProductSearchState.Idle -> Text(
                if (onSaveToTemplate != null) {
                    L10n.str(R.string.type_product_tap_search_adds)
                } else {
                    L10n.str(R.string.type_product_tap_search_most)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            ProductSearchState.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp))
                Text(L10n.str(R.string.searching))
            }
            is ProductSearchState.Error -> Text(current.reason, color = MaterialTheme.colorScheme.error)
            is ProductSearchState.Results -> if (current.products.isEmpty()) {
                Text(
                    if (spainOnly) L10n.str(R.string.no_results_try_other_name_or_spain) else L10n.str(R.string.no_results_try_other_name),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
                    items(current.products, key = { it.barcode }) { product ->
                        SearchResultRow(
                            product = product,
                            added = product.barcode in addedBarcodes,
                            addDescription = addDescription,
                            onOpen = { detail = product },
                            onAdd = { add(product) },
                            onSaveToTemplate = onSaveToTemplate?.let { save -> { save(product) } }
                        )
                    }
                }
            }
        }
    }

    detail?.let { product ->
        ProductDetailSheet(
            name = product.name,
            imageUrl = product.imageUrl,
            info = product.info,
            onDismiss = { detail = null },
            actions = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { add(product); detail = null }, enabled = product.barcode !in addedBarcodes) {
                        ButtonContent(Icons.Filled.Add, addDescription)
                    }
                    if (onSaveToTemplate != null) {
                        OutlinedButton(onClick = { onSaveToTemplate(product) }) {
                            ButtonContent(Icons.Filled.BookmarkAdd, L10n.str(R.string.template_short))
                        }
                    }
                }
            }
        )
    }
}

@Composable
fun SectionLabel(text: String, top: androidx.compose.ui.unit.Dp = 0.dp) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = top, bottom = 4.dp)
    )
}

