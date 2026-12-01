package org.calamares.miga.ui.components

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.platform.LocalClipboard
import android.content.ClipData
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.material3.Button
import org.calamares.miga.data.ai.OpenRouterModels
import kotlinx.coroutines.flow.first

import org.calamares.miga.data.ai.AiProvider
import org.calamares.miga.data.ai.defaultModelFor
import org.calamares.miga.data.ai.ProviderModels
import org.calamares.miga.MigaApp
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.RadioButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.data.support.ErrorDetail

/**
 * Two-level error: a summary for the user and, when present, a "Show details" section with the
 * technical part (model answer, HTTP code...) that can be copied to report it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ErrorMessage(reason: String, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    var showDetail by remember { mutableStateOf(false) }
    var showModelPicker by remember { mutableStateOf(false) }
    val detail = ErrorDetail.detail(reason)
    Column(modifier = modifier) {
        Text(ErrorDetail.summary(reason), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        FlowRow {
            if (onRetry != null) TextButton(onClick = onRetry) { Text(L10n.str(R.string.retry)) }
            // AI errors (quota, model down, odd answer...): offer to try another model.
            if (onRetry != null && ErrorDetail.isAiError(reason)) {
                TextButton(onClick = { showModelPicker = true }) { Text(L10n.str(R.string.change_model)) }
            }
            if (detail != null) TextButton(onClick = { showDetail = true }) { Text(L10n.str(R.string.view_details)) }
        }
    }
    if (showDetail && detail != null) ErrorDetailDialog(detail = detail, onDismiss = { showDetail = false })
    if (showModelPicker && onRetry != null) {
        AiModelPickerSheet(onPicked = { showModelPicker = false; onRetry() }, onDismiss = { showModelPicker = false })
    }
}

/**
 * Sheet to switch models after an AI error and retry. It lists every provider with a key, in
 * priority order, and lets the user pick a model for each. "Retry" saves the choices as defaults
 * and repeats the operation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiModelPickerSheet(onPicked: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { (context.applicationContext as MigaApp).settingsRepository }
    val scope = rememberCoroutineScope()
    val order by settings.observeProviderOrder().collectAsStateWithLifecycle(initialValue = AiProvider.entries.toList())
    val disabled by settings.observeDisabledProviders().collectAsStateWithLifecycle(initialValue = emptySet())
    val keys = AiProvider.entries.associateWith { settings.observeApiKey(it).collectAsStateWithLifecycle(initialValue = "").value }
    val models = AiProvider.entries.associateWith { settings.observeModel(it).collectAsStateWithLifecycle(initialValue = defaultModelFor(it)).value }
    val customBaseUrl by settings.observeCustomBaseUrl().collectAsStateWithLifecycle(initialValue = "")
    /** Models of the user's account for the providers that list them (see ProviderModels). */
    val accountModels = remember { mutableStateMapOf<AiProvider, List<String>>() }
    LaunchedEffect(keys, customBaseUrl) {
        for (provider in AiProvider.entries - AiProvider.OPENROUTER) {
            val key = keys[provider].orEmpty()
            if (key.isBlank() && provider != AiProvider.CUSTOM) continue
            val baseUrl = customBaseUrl.takeIf { provider == AiProvider.CUSTOM }
            ProviderModels.fetch(provider, key, baseUrl)?.let { accountModels[provider] = it }
        }
    }
    var openRouterCatalog by remember { mutableStateOf(OpenRouterModels.cached().orEmpty()) }
    LaunchedEffect(keys[AiProvider.OPENROUTER]) {
        if (!keys[AiProvider.OPENROUTER].isNullOrBlank()) OpenRouterModels.fetch()?.let { openRouterCatalog = it }
    }
    /** Model chosen in this sheet for each provider (no entry keeps the saved one). */
    val selection = remember { mutableStateMapOf<AiProvider, String>() }

    fun savedModel(provider: AiProvider): String = models[provider].orEmpty()

    fun hasKey(provider: AiProvider): Boolean =
        if (provider == AiProvider.CUSTOM) customBaseUrl.isNotBlank() else keys[provider].orEmpty().isNotBlank()

    fun modelsFor(provider: AiProvider): List<String> {
        val saved = listOfNotNull(savedModel(provider).takeIf { it.isNotBlank() })
        // OpenRouter: the first free models of the catalogue plus the chosen one; the full
        // catalogue is in Settings.
        val offered = if (provider == AiProvider.OPENROUTER) openRouterCatalog.filter { it.isFree }.take(15).map { it.id }
        else accountModels[provider].orEmpty()
        return (saved + offered).distinct()
    }

    fun saveAndRetry() {
        scope.launch {
            for ((provider, model) in selection.toMap()) {
                // An OpenRouter model missing from the catalogue keeps what was known of the saved one.
                val readsImages = ProviderModels.knownImageSupport(provider, model)
                    ?: settings.observeModelImages(provider).first().takeIf { provider == AiProvider.OPENROUTER }
                settings.setModel(provider, model, readsImages)
            }
            onPicked()
        }
    }

    val providers = order.filter { hasKey(it) && it !in disabled }

    // In a window of its own: it is often opened from an error shown inside a dialog.
    DialogSheet(onDismissRequest = onDismiss) {
        // The list scrolls and the button stays below it, always visible however many models
        // there are.
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 8.dp),
            modifier = Modifier.weight(1f, fill = false)
        ) {
            item {
                Text(L10n.str(R.string.change_model_title), style = MaterialTheme.typography.titleLarge)
                Text(
                    L10n.str(R.string.change_model_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                )
            }
            if (providers.isEmpty()) {
                item {
                    Text(L10n.str(R.string.no_ai_keys), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 8.dp))
                }
            }
            providers.forEachIndexed { index, groupProvider ->
                item(key = "header-${groupProvider.name}") {
                    Text(
                        "${index + 1}. ${groupProvider.label}",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
                    )
                }
                items(modelsFor(groupProvider), key = { "${groupProvider.name}-$it" }) { model ->
                    val selected = (selection[groupProvider] ?: savedModel(groupProvider)) == model
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .selectable(selected = selected, role = Role.RadioButton, onClick = { selection[groupProvider] = model })
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selected, onClick = null)
                        Text(model, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        if (groupProvider == AiProvider.OPENROUTER && openRouterCatalog.any { it.id == model && it.isFree }) {
                            Text(
                                L10n.str(R.string.ai_free),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                        }
                        if (ProviderModels.readsImages(groupProvider, model)) {
                            Text(
                                L10n.str(R.string.ai_images_badge),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                        }
                        if (model == savedModel(groupProvider)) {
                            Text(
                                L10n.str(R.string.current_model),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                        }
                    }
                }
            }
        }
        if (providers.isNotEmpty()) {
            Button(
                onClick = { saveAndRetry() },
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)
            ) {
                Text(L10n.str(R.string.retry_with_these_models))
            }
        }
    }
}

/** A function that copies a text to the clipboard, for a "Copy" button. */
@Composable
fun rememberCopyToClipboard(): (String) -> Unit {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    return remember(clipboard, scope) {
        { text -> scope.launch { clipboard.setClipEntry(ClipData.newPlainText(null, text).toClipEntry()) } }
    }
}

@Composable
fun ErrorDetailDialog(detail: String, onDismiss: () -> Unit) {
    val copy = rememberCopyToClipboard()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(L10n.str(R.string.error_details)) },
        text = {
            Column(modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                SelectionContainer { Text(detail, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = { TextButton(onClick = { copy(detail) }) { Text(L10n.str(R.string.copy)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L10n.str(R.string.close)) } }
    )
}
