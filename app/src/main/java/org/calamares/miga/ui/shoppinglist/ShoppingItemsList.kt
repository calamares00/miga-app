package org.calamares.miga.ui.shoppinglist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.data.model.CategoryStyle
import org.calamares.miga.data.model.ShoppingListItem
import org.calamares.miga.data.model.ShoppingSections
import org.calamares.miga.data.model.ShoppingVisuals
import org.calamares.miga.data.model.displayCategoryName

internal const val CART_KEY = "__cart__"
internal const val MISSING_KEY = "__missing__"

/**
 * The items still to buy (grouped as chosen; an ungrouped list has no headers), then what they
 * didn't have and the trolley. Each group folds away; [collapsed] holds the folded group names
 * ([CART_KEY] and [MISSING_KEY] for the last two).
 */
@Composable
internal fun ShoppingItemsList(
    sections: ShoppingSections,
    collapsed: Set<String>,
    onToggleCollapsed: (String) -> Unit,
    onClearCart: (() -> Unit)?,
    modifier: Modifier = Modifier,
    row: @Composable (ShoppingListItem) -> Unit
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        sections.pending.forEach { group ->
            if (group.categoryName != ShoppingSections.UNGROUPED) {
                item(key = "header_${group.categoryName}") {
                    CategoryHeader(
                        title = displayCategoryName(group.categoryName),
                        count = group.items.size,
                        style = ShoppingVisuals.categoryStyle(group.categoryName),
                        collapsed = group.categoryName in collapsed,
                        onToggle = { onToggleCollapsed(group.categoryName) }
                    )
                }
            }
            if (group.categoryName !in collapsed) {
                items(group.items, key = { it.id }) { shoppingItem -> row(shoppingItem) }
            }
        }
        section(MISSING_KEY, L10n.str(R.string.not_available), CategoryStyle("🚫", 0xFFC1633D), sections.missing, collapsed, onToggleCollapsed, null, row)
        section(CART_KEY, L10n.str(R.string.trolley), CategoryStyle("🛒", 0xFF7B8794), sections.cart, collapsed, onToggleCollapsed, onClearCart, row)
        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

private fun LazyListScope.section(
    key: String,
    title: String,
    style: CategoryStyle,
    items: List<ShoppingListItem>,
    collapsed: Set<String>,
    onToggleCollapsed: (String) -> Unit,
    onClear: (() -> Unit)?,
    row: @Composable (ShoppingListItem) -> Unit
) {
    if (items.isEmpty()) return
    item(key = "header_$key") {
        CategoryHeader(
            title = title,
            count = items.size,
            style = style,
            collapsed = key in collapsed,
            onToggle = { onToggleCollapsed(key) },
            trailing = { if (onClear != null) TextButton(onClick = onClear) { Text(L10n.str(R.string.remove)) } }
        )
    }
    if (key !in collapsed) {
        items(items, key = { it.id }) { shoppingItem -> row(shoppingItem) }
    }
}
