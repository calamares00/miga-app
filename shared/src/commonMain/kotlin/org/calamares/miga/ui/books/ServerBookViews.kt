package org.calamares.miga.ui.books

import org.calamares.miga.data.sync.ServerBookDto
import org.calamares.miga.ui.common.fileSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.data.model.BookColor
import org.calamares.miga.data.sync.PERSON_NAME_MAX

/** A server book this phone does not have, listed under "Available on the server". */
data class AvailableServerBook(val connectionId: Long, val connectionLabel: String, val dto: ServerBookDto)

/** Header of "Available on the server" in the books list: tap to show or hide them. */
@Composable
fun AvailableServerBooksHeader(count: Int, expanded: Boolean, onToggle: () -> Unit, onManage: (() -> Unit)?) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onToggle),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text(
                L10n.str(R.string.available_on_server_n, count),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Icon(
                if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = L10n.str(if (expanded) R.string.collapse_all else R.string.expand_all),
                modifier = Modifier.padding(start = 4.dp)
            )
        }
        if (onManage != null) TextButton(onClick = onManage) { Text(L10n.str(R.string.manage)) }
    }
}

/** A server book the phone does not have, with "Add". */
@Composable
fun AvailableServerBookRow(book: AvailableServerBook, showServer: Boolean, busy: Boolean, onAdd: () -> Unit, modifier: Modifier = Modifier) {
    val dto = book.dto
    OutlinedCard(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(width = 40.dp, height = 52.dp).clip(RoundedCornerShape(8.dp)).background(Color(BookColor.of(dto.coverColor, dto.name).argb)),
                contentAlignment = Alignment.Center
            ) { BookSymbol(dto.coverEmoji, 22.dp) }
            Column(modifier = Modifier.weight(1f)) {
                Text(dto.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(
                        if (dto.recipeCount == 1) L10n.str(R.string.recipe_count_one) else L10n.str(R.string.recipe_count_many, dto.recipeCount),
                        fileSize(dto.bytes),
                        L10n.str(R.string.read_only_book).takeIf { !dto.editable },
                        book.connectionLabel.takeIf { showServer }
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (busy) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
            } else {
                FilledTonalButton(onClick = onAdd) { Text(L10n.str(R.string.add)) }
            }
        }
    }
}

/** "Add" a server book: on the phone (downloaded) or online; the admin's choice comes first. */
@Composable
fun AddServerBookDialog(book: AvailableServerBook, onAdd: (online: Boolean) -> Unit, onDismiss: () -> Unit) {
    val dto = book.dto
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(L10n.str(R.string.add_server_book_x, dto.name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val phone: @Composable () -> Unit = {
                    ModeChoice(
                        Icons.Filled.PhoneAndroid,
                        L10n.str(R.string.server_books_on_device),
                        L10n.str(R.string.add_on_phone_desc, fileSize(dto.bytes)),
                        suggested = !dto.onlineByDefault
                    ) { onAdd(false) }
                }
                val online: @Composable () -> Unit = {
                    ModeChoice(
                        Icons.Filled.Cloud,
                        L10n.str(R.string.server_books_mode_server),
                        L10n.str(R.string.add_online_desc),
                        suggested = dto.onlineByDefault,
                        note = L10n.str(R.string.add_mode_suggested).takeIf { dto.onlineByDefault }
                    ) { onAdd(true) }
                }
                if (dto.onlineByDefault) { online(); phone() } else { phone(); online() }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(L10n.str(R.string.cancel)) } }
    )
}

@Composable
private fun ModeChoice(icon: ImageVector, title: String, description: String, suggested: Boolean, note: String? = null, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = if (suggested) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, contentDescription = null)
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(description, style = MaterialTheme.typography.bodySmall)
                // Only the admin's choice is called "suggested"; otherwise the phone simply comes first.
                if (note != null) Text(note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

/**
 * "What's your name?", asked once per server that knows people (miga-server 1.12.0), so its admin
 * knows whose phone this is. Nothing is filled in; it can be skipped.
 */
@Composable
fun PersonNameDialog(serverLabel: String, onSave: (String) -> Unit, onSkip: () -> Unit) {
    var name by rememberSaveable(serverLabel) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onSkip,
        icon = { Icon(Icons.Filled.Person, contentDescription = null) },
        title = { Text(L10n.str(R.string.person_prompt_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(L10n.str(R.string.person_prompt_body, serverLabel))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(PERSON_NAME_MAX) },
                    label = { Text(L10n.str(R.string.your_name)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name.trim()) }, enabled = name.isNotBlank()) { Text(L10n.str(R.string.save)) } },
        dismissButton = { TextButton(onClick = onSkip) { Text(L10n.str(R.string.not_now)) } }
    )
}
