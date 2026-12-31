package org.calamares.miga.ui.editor

import androidx.compose.material3.AssistChip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import org.calamares.miga.AppLocale
import org.calamares.miga.data.model.ContentKind
import org.calamares.miga.data.model.RecipeCategories
import org.calamares.miga.data.content.ContentCleanup
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.text.KeyboardOptions
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.ui.components.CountryPickerDialog
import org.calamares.miga.data.model.RecipeOrigin
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.Surface
import org.calamares.miga.data.vision.NewLabels
import androidx.compose.material.icons.filled.NewLabel
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.InputChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

@Composable
internal fun PhotosRow(viewModel: RecipeEditorViewModel, onAddPhoto: () -> Unit, onEditPhoto: (PhotoUi) -> Unit) {
    Section(title = L10n.str(R.string.photos)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(viewModel.photos, key = { it.uri }) { photo ->
                Box(modifier = Modifier.size(88.dp)) {
                    AsyncImage(
                        model = photo.uri,
                        contentDescription = L10n.str(R.string.edit_photo),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onEditPhoto(photo) }
                    )
                    IconButton(
                        onClick = { viewModel.removePhoto(photo) },
                        modifier = Modifier.size(24.dp).align(Alignment.TopEnd)
                    ) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = L10n.str(R.string.remove_photo),
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier
                                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(50))
                        )
                    }
                    IconButton(
                        onClick = { viewModel.setCoverPhoto(photo) },
                        modifier = Modifier.size(24.dp).align(Alignment.BottomStart)
                    ) {
                        Icon(
                            if (photo.isCover) Icons.Filled.Star else Icons.Filled.StarBorder,
                            contentDescription = if (photo.isCover) L10n.str(R.string.cover_photo) else L10n.str(R.string.set_cover),
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier
                                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(50))
                        )
                    }
                }
            }
            item {
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable(onClick = onAddPhoto),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.AddAPhoto, contentDescription = L10n.str(R.string.add_photo))
                }
            }
        }
    }
}

/**
 * Where the recipe comes from: free text ("México", "Córdoba", "cocina tailandesa") with the flag
 * of its country, guessed from the text or picked from the list by tapping the flag.
 */
@Composable
internal fun OriginField(
    value: String,
    countryCode: String?,
    onValueChange: (String) -> Unit,
    onPickCountry: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    var picking by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(L10n.str(R.string.origin)) },
        placeholder = { Text(L10n.str(R.string.origin_hint)) },
        singleLine = true,
        leadingIcon = {
            IconButton(onClick = { picking = true }) {
                val flag = RecipeOrigin.flag(countryCode)
                if (flag != null) {
                    Text(flag, style = MaterialTheme.typography.titleLarge)
                } else {
                    Icon(Icons.Filled.Public, contentDescription = L10n.str(R.string.origin_country))
                }
            }
        },
        supportingText = {
            Text(
                countryCode?.let { RecipeOrigin.countryName(it) } ?: L10n.str(R.string.origin_tap_flag),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        modifier = modifier
    )
    if (picking) {
        CountryPickerDialog(
            selected = countryCode,
            onPick = { code -> onPickCountry(code); picking = false },
            onDismiss = { picking = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CategoryField(value: String, suggestions: List<String>, onValueChange: (String) -> Unit, modifier: Modifier = Modifier) {
    var expanded by remember { mutableStateOf(false) }
    val language = AppLocale.locale().language
    // "postre" when "Postres" exists, or "Tartas" when "Repostería" does: offered instead of
    // creating a near duplicate.
    val similar = remember(value, suggestions) {
        ContentCleanup.similarExisting(ContentKind.CATEGORY, value, suggestions, language)
            ?: RecipeCategories.builtInFor(value)?.name(language)?.takeIf { name -> name != value && suggestions.any { it.equals(name, ignoreCase = true) } }
    }
    Column(modifier = modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = { onValueChange(it); expanded = true },
            label = { Text(L10n.str(R.string.category)) },
            placeholder = { Text(L10n.str(R.string.e_g_desserts_soups_pasta)) },
            supportingText = similar?.let { name ->
                {
                    Text(
                        L10n.str(R.string.did_you_mean_x, name),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { onValueChange(name); expanded = false }
                    )
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
        if (expanded && suggestions.isNotEmpty()) {
            val filtered = suggestions.filter { it.contains(value, ignoreCase = true) && it != value }
            if (filtered.isNotEmpty()) {
                Column {
                    filtered.take(5).forEach { suggestion ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onValueChange(suggestion); expanded = false }
                                .padding(vertical = 6.dp)
                        ) {
                            Text(suggestion)
                            RecipeCategories.description(suggestion, language)?.let { description ->
                                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Picks several utensils or tags without listing every one that exists: the chosen ones are shown
 * as removable chips, and a field below suggests matches while typing ([popular] ones, the most
 * used, when it is focused and empty). Several can be typed at once separated by commas, and a
 * name that does not exist yet is created.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun ChipMultiSelect(
    selected: List<String>,
    available: List<String>,
    popular: List<String>,
    onToggle: (String) -> Unit,
    onAddCustom: (String) -> Unit,
    label: String,
    kind: ContentKind
) {
    var text by remember { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    /** The field only shows after tapping "Add", so the chips take little room. */
    var adding by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    // Not remembered: [selected] is a state list that changes without changing identity, and
    // filtering a few hundred names on each recomposition is cheap.
    val allOptions = (available + selected).distinct()
    val fragment = text.trim()

    /** Each name as an existing one when it matches ignoring case, otherwise as a new one. */
    fun commit(names: List<String>) {
        names.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.forEach { name ->
            val existing = allOptions.firstOrNull { it.equals(name, ignoreCase = true) }
            if (existing == null) onAddCustom(name) else if (existing !in selected) onToggle(existing)
        }
    }

    val matches = if (fragment.isEmpty()) {
        // On an empty field: the most used, or the first ones while nothing is used yet.
        if (focused) (popular + available).distinct().filter { it !in selected }.take(MAX_SUGGESTIONS) else emptyList()
    } else {
        available.filter { it !in selected && it.contains(fragment, ignoreCase = true) }
            .sortedWith(compareBy({ !it.startsWith(fragment, ignoreCase = true) }, { it.lowercase() }))
            .take(MAX_SUGGESTIONS)
    }
    // "bol grnade" when "Bol grande" exists: offered instead of creating a near duplicate.
    val similar = if (fragment.isEmpty()) null else ContentCleanup.similarExisting(kind, fragment, allOptions, AppLocale.locale().language)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            selected.forEach { option ->
                InputChip(
                    selected = true,
                    onClick = { onToggle(option) },
                    label = { Text(option) },
                    trailingIcon = {
                        Icon(Icons.Filled.Close, contentDescription = L10n.str(R.string.remove_x, option), modifier = Modifier.size(18.dp))
                    }
                )
            }
            if (!adding) {
                AssistChip(
                    onClick = { adding = true },
                    label = { Text(L10n.str(R.string.add)) },
                    leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.semantics { contentDescription = label }
                )
            }
        }
        if (adding) LaunchedEffect(Unit) { focusRequester.requestFocus() }
        if (adding) OutlinedTextField(
            value = text,
            onValueChange = { value ->
                if (value.any { it == ',' || it == ';' || it == '\n' }) {
                    val parts = value.split(',', ';', '\n')
                    commit(parts.dropLast(1))
                    text = parts.last().trimStart()
                } else {
                    text = value
                }
            },
            label = { Text(label) },
            placeholder = { Text(L10n.str(R.string.separate_with_commas)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { commit(listOf(text)); text = "" }),
            trailingIcon = {
                if (fragment.isNotEmpty()) {
                    IconButton(onClick = { commit(listOf(text)); text = "" }) {
                        Icon(Icons.Filled.Add, contentDescription = L10n.str(R.string.add))
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester).onFocusChanged { state ->
                // Leaving an empty field hides it again.
                if (focused && !state.isFocused && text.isBlank()) adding = false
                focused = state.isFocused
            }
        )
        if (matches.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                matches.forEach { option ->
                    SuggestionChip(onClick = { commit(listOf(option)); text = "" }, label = { Text(option) })
                }
            }
        }
        if (similar != null && similar !in selected && similar !in matches) {
            Text(
                L10n.str(R.string.did_you_mean_x, similar),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable { commit(listOf(similar)); text = "" }
            )
        }
    }
}

internal const val MAX_SUGGESTIONS = 8

/** Parts of the form the tabs jump to: basics, ingredients, steps, more. */
internal const val EDITOR_SECTIONS = 4

@Composable
internal fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        content()
    }
}

/** Editor section styled like the Settings groups: rounded container and a title with an icon. */
@Composable
internal fun EditorCard(title: String?, icon: ImageVector?, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (title != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
        content()
    }
}

/**
 * After an AI fill: the category and equipment that do not exist yet and will be created on saving
 * (the AI is asked to reuse the existing ones, so these are the ones where none fitted).
 */
@Composable
internal fun NewLabelsNotice(labels: NewLabels) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Filled.NewLabel, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            Spacer(modifier = Modifier.width(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(L10n.str(R.string.new_labels_title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
                labels.category?.let {
                    Text(L10n.str(R.string.new_labels_category_x, it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                }
                if (labels.equipment.isNotEmpty()) {
                    Text(
                        L10n.str(R.string.new_labels_equipment_x, labels.equipment.joinToString(", ")),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }
    }
}

/** A recipe read from a web page and then improved by the assistant: what changed, and undo. */
@Composable
internal fun WebPolishNotice(changes: List<String>, onUndo: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(L10n.str(R.string.web_polish_title), style = MaterialTheme.typography.titleSmall)
            changes.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
            TextButton(onClick = onUndo) { Text(L10n.str(R.string.web_polish_undo)) }
        }
    }
}
