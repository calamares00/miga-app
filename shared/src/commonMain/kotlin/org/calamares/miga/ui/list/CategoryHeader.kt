package org.calamares.miga.ui.list

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material.icons.filled.ExpandMore
import org.calamares.miga.L10n
import org.calamares.miga.R
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Category
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** "Group by category" in the menu of a book, on the phone or online. */
@Composable
fun GroupByCategoryItem(grouped: Boolean, onChange: (Boolean) -> Unit) {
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
fun CategoryHeader(name: String, count: Int, collapsed: Boolean, enabled: Boolean, onToggle: () -> Unit) {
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
            Text(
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
