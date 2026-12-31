// Pieces the shared screens call whose Android version depends on something not ported yet.
package org.calamares.miga.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Without the retry and the choice of another model, which need the cooking assistant. */
@Composable
@Suppress("UNUSED_PARAMETER")
fun ErrorMessage(reason: String, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    Text(reason, color = MaterialTheme.colorScheme.error, modifier = modifier)
}

/** The notice alone, without "Report", which writes an email. */
@Composable
@Suppress("UNUSED_PARAMETER")
fun AiContentNotice(feature: String, content: () -> String, modifier: Modifier = Modifier, text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}
