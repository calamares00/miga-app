package org.calamares.miga.ui.shoppinglist

import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Store
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.data.model.ShoppingGrouping
import org.calamares.miga.data.model.ShoppingSections
import org.calamares.miga.data.model.ShoppingStore
import org.calamares.miga.data.model.ShoppingSuggestion
import org.calamares.miga.data.model.ShoppingTemplate
import org.calamares.miga.data.model.UNCATEGORIZED_INGREDIENT_LABEL
import org.calamares.miga.data.model.displayCategoryName

/**
 * Top bar button that chooses how the list is grouped: by category (default), not at all, or by the
 * aisles of a saved supermarket.
 */
@Composable
internal fun GroupingButton(
    grouping: ShoppingGrouping,
    selectedStore: ShoppingStore?,
    stores: List<ShoppingStore>,
    onSelectGrouping: (ShoppingGrouping) -> Unit,
    onSelectStore: (Long) -> Unit,
    onManageStores: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val label = selectedStore?.name ?: if (grouping == ShoppingGrouping.NONE) L10n.str(R.string.ungrouped) else L10n.str(R.string.by_category)
    Box {
        TextButton(
            onClick = { expanded = true },
            modifier = Modifier.semantics { contentDescription = L10n.str(R.string.grouping_x, label) }
        ) {
            if (selectedStore != null) {
                Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(Color(selectedStore.argb)))
                Spacer(modifier = Modifier.size(6.dp))
            }
            // With a large system font the name would leave no room for the list's title: the
            // button keeps only an icon (its label is still read out, see above).
            if (LocalDensity.current.fontScale > 1.3f) {
                Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = null, modifier = Modifier.size(22.dp))
            } else {
                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 120.dp))
            }
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            MenuLabel(L10n.str(R.string.group_list))
            GroupingItem(
                title = L10n.str(R.string.by_category),
                description = L10n.str(R.string.by_category_desc),
                icon = { Icon(Icons.Filled.Category, null) },
                selected = selectedStore == null && grouping == ShoppingGrouping.CATEGORIES,
                onClick = { expanded = false; onSelectGrouping(ShoppingGrouping.CATEGORIES) }
            )
            GroupingItem(
                title = L10n.str(R.string.ungrouped),
                description = L10n.str(R.string.ungrouped_desc),
                icon = { Icon(Icons.AutoMirrored.Filled.ViewList, null) },
                selected = selectedStore == null && grouping == ShoppingGrouping.NONE,
                onClick = { expanded = false; onSelectGrouping(ShoppingGrouping.NONE) }
            )
            HorizontalDivider()
            MenuLabel(L10n.str(R.string.by_my_shop_aisles))
            stores.forEach { store ->
                GroupingItem(
                    title = store.name,
                    description = null,
                    icon = { Box(modifier = Modifier.size(14.dp).clip(CircleShape).background(Color(store.argb))) },
                    selected = store.id == selectedStore?.id,
                    onClick = { expanded = false; onSelectStore(store.id) }
                )
            }
            DropdownMenuItem(
                text = { Text(if (stores.isEmpty()) L10n.str(R.string.add_supermarket) else L10n.str(R.string.manage_supermarkets), color = MaterialTheme.colorScheme.primary) },
                leadingIcon = { Icon(Icons.Filled.Store, null, tint = MaterialTheme.colorScheme.primary) },
                onClick = { expanded = false; onManageStores() }
            )
        }
    }
}

@Composable
private fun MenuLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
    )
}

@Composable
private fun GroupingItem(title: String, description: String?, icon: @Composable () -> Unit, selected: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = {
            Column(modifier = Modifier.widthIn(max = 240.dp)) {
                Text(title)
                if (description != null) {
                    Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        leadingIcon = icon,
        trailingIcon = { if (selected) Icon(Icons.Filled.Check, contentDescription = null) },
        onClick = onClick
    )
}

/** Usual items and templates, one tap each, under the add field. */
@Composable
internal fun QuickPicks(
    usualItems: List<ShoppingSuggestion>,
    templates: List<ShoppingTemplate>,
    onAddUsual: (ShoppingSuggestion) -> Unit,
    onApplyTemplate: (ShoppingTemplate) -> Unit
) {
    if (usualItems.isEmpty() && templates.isEmpty()) return
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (usualItems.isNotEmpty()) {
            Text(L10n.str(R.string.usual_items), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            usualItems.forEach { suggestion ->
                AssistChip(
                    onClick = { onAddUsual(suggestion) },
                    label = { Text(suggestion.name) },
                    leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary) }
                )
            }
        }
        templates.forEach { template ->
            AssistChip(
                onClick = { onApplyTemplate(template) },
                label = { Text(template.name) },
                leadingIcon = { Icon(Icons.Filled.Bookmarks, contentDescription = null, modifier = Modifier.size(16.dp)) }
            )
        }
    }
}

/** Big counter at the top of the shop view: what is left, the trolley and the next aisle. */
@Composable
internal fun ShopCounter(sections: ShoppingSections, modifier: Modifier = Modifier) {
    val left = sections.pendingCount
    val cart = sections.cart.size
    val missing = sections.missing.size
    val next = sections.pending.firstOrNull()?.categoryName?.takeIf { it != ShoppingSections.UNGROUPED && it != UNCATEGORIZED_INGREDIENT_LABEL }
    Surface(color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary, shape = MaterialTheme.shapes.large, modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                if (left == 0) L10n.str(R.string.all_in_trolley) else L10n.plural(R.plurals.x_left, left),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            val details = buildList {
                add(L10n.str(R.string.x_in_trolley, cart))
                if (missing > 0) add(L10n.plural(R.plurals.out_of_stock_x, missing))
                if (next != null) add(L10n.str(R.string.next_x, displayCategoryName(next)))
            }
            Text(details.joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
            Spacer(modifier = Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { if (sections.totalCount == 0) 0f else (cart + missing).toFloat() / sections.totalCount },
                color = MaterialTheme.colorScheme.onPrimary,
                trackColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.3f),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** Bottom of the shop view: add while shopping and finish. */
@Composable
internal fun ShopBottomBar(canFinish: Boolean, onAdd: () -> Unit, onFinish: () -> Unit) {
    Surface(tonalElevation = 3.dp, shadowElevation = 6.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(onClick = onAdd, modifier = Modifier.height(52.dp)) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(modifier = Modifier.size(6.dp))
                Text(L10n.str(R.string.add))
            }
            Button(onClick = onFinish, enabled = canFinish, modifier = Modifier.weight(1f).height(52.dp)) {
                Icon(Icons.Filled.Done, contentDescription = null)
                Spacer(modifier = Modifier.size(6.dp))
                Text(L10n.str(R.string.finish_shopping))
            }
        }
    }
}

@Composable
internal fun FinishShoppingDialog(cartCount: Int, missingCount: Int, onFinish: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Done, contentDescription = null) },
        title = { Text(L10n.str(R.string.finish_shopping_q)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (cartCount > 0) Text(L10n.str(R.string.finish_shopping_text, cartCount))
                if (missingCount > 0) Text(L10n.str(R.string.finish_shopping_missing, missingCount))
            }
        },
        confirmButton = { TextButton(onClick = onFinish) { Text(L10n.str(R.string.finish)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L10n.str(R.string.keep_shopping)) } }
    )
}
