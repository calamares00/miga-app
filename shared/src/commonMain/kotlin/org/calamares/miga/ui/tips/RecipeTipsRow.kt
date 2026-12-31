package org.calamares.miga.ui.tips

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.unit.dp
import org.calamares.miga.L10n
import org.calamares.miga.R

const val OWN_TIP_EMOJI = "📌"
const val GENERAL_TIP_EMOJI = "💡"

/**
 * The way to a recipe's tips. [own] tells the ones the recipe brings (a pin, highlighted) from
 * Miga's general ones that fit it (a light bulb, plain).
 */
@Composable
fun RecipeTipsRow(count: Int, own: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val content = if (own) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        color = if (own) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(if (own) OWN_TIP_EMOJI else GENERAL_TIP_EMOJI, style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                L10n.plural(if (own) R.plurals.recipe_own_tips_x else R.plurals.recipe_general_tips_x, count),
                style = MaterialTheme.typography.titleSmall,
                color = content,
                modifier = Modifier.weight(1f)
            )
            Icon(Icons.Filled.ExpandMore, contentDescription = null, tint = content, modifier = Modifier.rotate(-90f))
        }
    }
}
