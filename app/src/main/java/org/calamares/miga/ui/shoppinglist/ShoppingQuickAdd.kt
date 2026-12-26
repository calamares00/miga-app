package org.calamares.miga.ui.shoppinglist

import android.Manifest
import android.content.pm.PackageManager
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.bestEffort
import org.calamares.miga.data.model.ParsedShoppingEntry
import org.calamares.miga.data.model.ShoppingEntryParser
import org.calamares.miga.data.model.ShoppingSuggestion
import org.calamares.miga.data.voice.DictationResult
import org.calamares.miga.data.voice.SpeechDictation
import org.calamares.miga.ui.components.rememberDictationLanguage

/**
 * Quick add, as a bottom sheet: type or dictate several items at once, or tap the usual ones.
 * Used while shopping and from the home screen widget (see QuickAddActivity), so it does not need
 * the rest of the shopping screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QuickAddSheet(
    listName: String,
    usualItems: List<ShoppingSuggestion>,
    onAdd: (List<ParsedShoppingEntry>) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))) {
        QuickAddPanel(listName = listName, usualItems = usualItems, onAdd = onAdd, onCancel = onDismiss)
    }
}

@Composable
internal fun QuickAddPanel(
    listName: String,
    usualItems: List<ShoppingSuggestion>,
    onAdd: (List<ParsedShoppingEntry>) -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    val dictationLanguage = rememberDictationLanguage()
    var text by rememberSaveable { mutableStateOf("") }
    // Dictation says "milk and eggs", so "and" separates items too once the user dictated.
    var dictated by rememberSaveable { mutableStateOf(false) }
    var listening by remember { mutableStateOf(false) }
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    val entries = remember(text, dictated) { ShoppingEntryParser.parse(text, splitOnY = dictated) }

    DisposableEffect(Unit) { onDispose { recognizer?.destroy() } }
    LaunchedEffect(Unit) { bestEffort { focus.requestFocus() } }

    fun append(piece: String) {
        val current = text.trim().trimEnd(',')
        text = if (current.isEmpty()) piece else "$current, $piece"
    }

    fun beginListening() {
        if (!SpeechDictation.isAvailable(context)) {
            error = L10n.str(R.string.speech_recognition_isnt_available_device)
            return
        }
        recognizer?.destroy()
        listening = true
        error = null
        recognizer = SpeechDictation.startListening(context, dictationLanguage) { result ->
            listening = false
            when (result) {
                is DictationResult.Success -> {
                    dictated = true
                    append(result.text)
                }
                is DictationResult.Error -> error = result.reason
            }
        }
    }

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) beginListening() else error = L10n.str(R.string.cant_dictate_without_microphone_permission)
    }

    fun submit() {
        if (entries.isNotEmpty()) onAdd(entries)
    }

    Column(
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(L10n.str(R.string.add_to_x, listName), style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
            placeholder = { Text(L10n.str(R.string.add_2_kg_tomatoes_milk)) },
            maxLines = 4,
            supportingText = error?.let { message -> { Text(message, color = MaterialTheme.colorScheme.error) } },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            trailingIcon = {
                IconButton(onClick = {
                    when {
                        listening -> recognizer?.stopListening()
                        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> beginListening()
                        else -> micPermission.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }) {
                    Icon(
                        imageVector = if (listening) Icons.Filled.Stop else Icons.Filled.Mic,
                        contentDescription = if (listening) L10n.str(R.string.stop_listening) else L10n.str(R.string.dictate_items),
                        tint = if (listening) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        )
        if (usualItems.isNotEmpty()) {
            Text(L10n.str(R.string.usual_items), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                usualItems.forEach { suggestion ->
                    SuggestionChip(
                        onClick = { append(suggestion.name) },
                        label = { Text(suggestion.name) },
                        icon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text(L10n.str(R.string.cancel)) }
            Button(onClick = { submit() }, enabled = entries.isNotEmpty(), modifier = Modifier.weight(1f)) {
                Text(if (entries.size > 1) L10n.str(R.string.add_x_items, entries.size) else L10n.str(R.string.add))
            }
        }
    }
}
