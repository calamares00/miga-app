package org.calamares.miga.ui.components

import org.calamares.miga.ui.common.showNotice
import org.calamares.miga.ui.common.openUrl
import org.calamares.miga.AppInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import org.calamares.miga.L10n
import org.calamares.miga.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.calamares.miga.data.support.AiContentReport
import org.calamares.miga.data.support.AiReportReason

/**
 * "Generated with AI" notice with a button to report the content (Google Play requirement for
 * generative AI apps). [feature] names the feature ("Import recipe", "Nutrition"...) and [content]
 * returns the generated text attached to the report. [text] replaces the standard notice where
 * the content needs more (health and nutrition are not medical advice).
 */
@Composable
fun AiContentNotice(
    feature: String,
    content: () -> String,
    modifier: Modifier = Modifier,
    text: String = L10n.str(R.string.ai_generated_may_contain_mistakes)
) {
    var reporting by remember { mutableStateOf(false) }
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            Icons.Filled.AutoAwesome,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).padding(start = 6.dp)
        )
        TextButton(onClick = { reporting = true }) {
            ButtonContent(Icons.Filled.Flag, L10n.str(R.string.report))
        }
    }
    if (reporting) {
        AiReportDialog(feature = feature, content = content, onDismiss = { reporting = false })
    }
}

@Composable
private fun AiReportDialog(feature: String, content: () -> String, onDismiss: () -> Unit) {
    var reason by remember { mutableStateOf(AiReportReason.OFFENSIVE) }
    var comment by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Flag, contentDescription = null) },
        title = { Text(L10n.str(R.string.report_ai_content)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    L10n.str(R.string.tell_us_whats_wrong_generated),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AiReportReason.entries.forEach { option ->
                    Row(
                        modifier = Modifier.fillMaxWidth().selectable(selected = reason == option, role = Role.RadioButton, onClick = { reason = option }),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = reason == option, onClick = null)
                        Text(option.label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                OutlinedTextField(
                    value = comment,
                    onValueChange = { comment = it },
                    label = { Text(L10n.str(R.string.comment_optional)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val subject = AiContentReport.subject(feature)
                val body = AiContentReport.body(feature, reason, comment, content(), AppInfo.version)
                if (!openUrl(AiContentReport.targetUrl(subject, body))) showNotice(L10n.str(R.string.theres_no_app_send_report))
                onDismiss()
            }) { Text(L10n.str(R.string.send_report)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L10n.str(R.string.cancel)) } }
    )
}
