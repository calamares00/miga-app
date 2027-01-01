package org.calamares.miga.ui.components

import org.calamares.miga.ui.common.rememberFileSaver
import org.calamares.miga.ui.common.fileSize
import org.calamares.miga.ui.common.showNotice
import org.calamares.miga.data.local.AppFiles
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.automirrored.filled.ShortText
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Button
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.data.export.ExportFormat
import org.calamares.miga.data.export.FileExportState
import org.calamares.miga.data.export.FileExports
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.calamares.miga.data.export.ShareAction

/**
 * The one "Share" sheet of a book, several books, a recipe or a selection: only the [actions] that
 * apply are offered, always in the same order and with the same words.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareSheet(title: String, actions: List<ShareAction>, onAction: (ShareAction) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.keepScrollInSheet()) {
            Column(
                modifier = Modifier.heightIn(max = sheetContentHeight(0.9f)).padding(start = 20.dp, end = 20.dp, bottom = 24.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    L10n.str(R.string.share_x, title),
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                ShareAction.entries.filter { it in actions && it.isAvailable }.forEach { action ->
                    val (icon, name, description) = when (action) {
                        ShareAction.SEND_FILE -> Triple(Icons.Filled.Share, R.string.share_action_send, R.string.share_action_send_desc)
                        ShareAction.LINK -> Triple(Icons.Filled.Link, R.string.share_action_link, R.string.share_action_link_desc)
                        ShareAction.PDF -> Triple(Icons.Filled.PictureAsPdf, R.string.export_format_pdf, R.string.export_format_pdf_desc)
                        ShareAction.IMAGE -> Triple(Icons.Filled.Image, R.string.export_format_image, R.string.export_format_image_desc)
                        ShareAction.TEXT -> Triple(Icons.AutoMirrored.Filled.ShortText, R.string.export_format_text, R.string.export_format_text_desc)
                        ShareAction.SAVE_COPY -> Triple(Icons.Filled.Archive, R.string.share_action_copy, R.string.export_format_miga_desc)
                    }
                    ExportOption(icon, L10n.str(name), L10n.str(description)) {
                        onDismiss()
                        onAction(action)
                    }
                }
            }
        }
    }
}

@Composable
private fun ExportOption(icon: ImageVector, title: String, description: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
            Column(modifier = Modifier.padding(start = 14.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * Shows the export in progress (see [FileExports]) and, when the file is ready, offers to save it
 * to the user's files or share it. Lives above the navigation, so it keeps working whatever screen
 * the user moves to while a long book is being exported.
 */
@Composable
fun FileExportHost() {
    val state by FileExports.state.collectAsStateWithLifecycle()
    // The progress dialog can be hidden to keep using the app; the result always shows.
    var progressHidden by remember { mutableStateOf(false) }
    LaunchedEffect(state is FileExportState.Running) {
        if (state !is FileExportState.Running) progressHidden = false
    }

    val ready = state as? FileExportState.Ready
    val saveFile = rememberFileSaver { saved ->
        showNotice(L10n.str(if (saved) R.string.pdf_saved else R.string.pdf_save_failed))
        if (saved) FileExports.dismiss()
    }

    // A book link is sent as text right away.
    val linkReady = state as? FileExportState.LinkReady
    LaunchedEffect(linkReady) {
        if (linkReady != null) {
            FileExports.shareLink(linkReady)
            FileExports.dismiss()
        }
    }

    // "Share book" goes straight to the share sheet instead of asking what to do with the file.
    LaunchedEffect(ready) {
        if (ready != null && ready.autoShare) {
            FileExports.share(ready)
            FileExports.dismiss()
        }
    }

    when (val current = state) {
        FileExportState.Idle, is FileExportState.LinkReady -> Unit

        is FileExportState.NeedsName -> {
            var name by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { FileExports.dismiss() },
                icon = { Icon(Icons.Filled.Share, contentDescription = null) },
                title = { Text(L10n.str(R.string.share_name_title)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(L10n.str(R.string.share_name_body), style = MaterialTheme.typography.bodyMedium)
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it.take(60) },
                            label = { Text(L10n.str(R.string.your_name)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { FileExports.continueWithName(name) }, enabled = name.isNotBlank()) {
                        Text(L10n.str(R.string.share))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { FileExports.continueWithName(null) }) { Text(L10n.str(R.string.share_without_name)) }
                }
            )
        }

        is FileExportState.Running -> if (!progressHidden) {
            AlertDialog(
                onDismissRequest = { progressHidden = true },
                icon = { Icon(formatIcon(current.format), contentDescription = null) },
                title = {
                    Text(
                        L10n.str(
                            if (current.format == ExportFormat.PDF) R.string.pdf_exporting_x else R.string.miga_file_exporting_x,
                            current.title
                        )
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (current.total > 0) {
                            LinearProgressIndicator(
                                progress = { current.current.toFloat() / current.total },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                if (current.uploading) L10n.str(R.string.share_link_uploading_x, current.current)
                                else FileExports.progressText(current.format, current.current, current.total),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(L10n.str(R.string.pdf_preparing), style = MaterialTheme.typography.bodyMedium)
                        }
                        Text(
                            L10n.str(R.string.pdf_export_running_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = { TextButton(onClick = { progressHidden = true }) { Text(L10n.str(R.string.hide)) } },
                dismissButton = { TextButton(onClick = { FileExports.cancel() }) { Text(L10n.str(R.string.cancel)) } }
            )
        }

        is FileExportState.Ready -> if (!current.autoShare) AlertDialog(
            onDismissRequest = { FileExports.dismiss() },
            icon = { Icon(formatIcon(current.format), contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text(L10n.str(R.string.export_ready_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(
                        L10n.str(R.string.export_ready_x, current.fileName, fileSize(AppFiles.size(current.file))),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    // One under the other at full width: side by side, a long label ("Compartir")
                    // wrapped and ended up lower than its icon on narrow screens.
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { FileExports.share(current); FileExports.dismiss() },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            ButtonContent(Icons.Filled.Share, L10n.str(R.string.share))
                        }
                        OutlinedButton(
                            onClick = {
                                saveFile(current.file, current.fileName, current.format.mimeType)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            ButtonContent(Icons.Filled.Save, L10n.str(R.string.save_to_files))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { FileExports.dismiss() }) { Text(L10n.str(R.string.close)) } }
        )

        is FileExportState.Failed -> AlertDialog(
            onDismissRequest = { FileExports.dismiss() },
            icon = { Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text(L10n.str(R.string.pdf_export_failed)) },
            text = { Text(current.message, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = { TextButton(onClick = { FileExports.dismiss() }) { Text(L10n.str(R.string.close)) } }
        )
    }
}

private fun formatIcon(format: ExportFormat): ImageVector = when (format) {
    ExportFormat.PDF -> Icons.Filled.PictureAsPdf
    ExportFormat.MIGA_FILE -> Icons.Filled.Archive
    ExportFormat.IMAGE -> Icons.Filled.Image
}
