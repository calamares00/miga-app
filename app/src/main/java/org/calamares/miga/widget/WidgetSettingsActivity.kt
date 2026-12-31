package org.calamares.miga.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material3.Button
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.rememberSliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.calamares.miga.L10n
import org.calamares.miga.MigaApp
import org.calamares.miga.R
import org.calamares.miga.android.R as AndroidR
import org.calamares.miga.data.model.ColorTheme
import org.calamares.miga.data.model.ShoppingGrouping
import org.calamares.miga.data.model.ShoppingListGroup
import org.calamares.miga.data.model.ShoppingListInfo
import org.calamares.miga.data.model.ThemeMode
import org.calamares.miga.data.model.displayCategoryName
import org.calamares.miga.ui.theme.MigaTheme
import org.calamares.miga.ui.theme.darkColorSchemeFor
import org.calamares.miga.ui.theme.lightColorSchemeFor
import kotlin.math.roundToInt

/**
 * Settings of one list widget (background, opacity, text size, icons, grouping, trolley), with a
 * preview. Opened by the launcher ("widget settings", and when the widget is placed on Android
 * 11 and older) and by the widget's gear button. Every change is applied to the widget at once,
 * so going back keeps it.
 */
class WidgetSettingsActivity : ComponentActivity() {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val appWidgetId = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        // Placing the widget succeeds even if the user goes back without touching anything.
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
        val glanceId = runCatching { GlanceAppWidgetManager(this).getGlanceIdBy(appWidgetId) }.getOrNull()
        if (glanceId == null) {
            finish()
            return
        }
        enableEdgeToEdge()
        val app = application as MigaApp
        val settings = app.settingsRepository
        val shopping = app.repository.shopping
        setContent {
            val themeMode by settings.observeThemeMode().collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
            val colorTheme by settings.observeColorTheme().collectAsStateWithLifecycle(initialValue = ColorTheme.DEFAULT)
            var style by remember { mutableStateOf<WidgetStyle?>(null) }
            val lists by remember { shopping.observeShoppingLists() }.collectAsStateWithLifecycle(initialValue = emptyList())
            val shared by remember { shopping.observeShoppingShared() }.collectAsStateWithLifecycle(initialValue = false)
            val chosenList = style?.listUid
            val preview by remember(chosenList) {
                val aisleOrder = combine(settings.observeShoppingStoreId(), shopping.observeShoppingStores()) { id, stores ->
                    stores.firstOrNull { it.id == id }?.aisleOrder.orEmpty()
                }
                val target = combine(settings.observeShoppingListUid(), shopping.observeShoppingLists()) { appUid, all ->
                    val uid = widgetListUid(chosenList, all.map { it.uid }, appUid)
                    uid to (all.firstOrNull { it.uid == uid }?.name ?: L10n.str(R.string.shopping))
                }
                val groups = target.flatMapLatest { (uid, name) -> shopping.observeShoppingGroups(uid).map { name to it } }
                combine(groups, settings.observeShoppingGrouping(), aisleOrder, settings.observeShoppingMissing()) { (name, items), grouping, order, missing ->
                    PreviewData(name, items, grouping, order, missing)
                }
            }.collectAsStateWithLifecycle(initialValue = null)
            LaunchedEffect(glanceId) {
                style = WidgetStyle.from(getAppWidgetState<Preferences>(this@WidgetSettingsActivity, PreferencesGlanceStateDefinition, glanceId))
            }
            val systemDark = isSystemInDarkTheme()
            val appDark = when (themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            MigaTheme(darkTheme = appDark, colorTheme = colorTheme) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val current = style ?: return@Surface
                    val widgetDark = when (current.theme) {
                        WidgetTheme.APP -> appDark
                        WidgetTheme.LIGHT -> false
                        WidgetTheme.DARK -> true
                    }
                    WidgetSettingsScreen(
                        style = current,
                        lists = lists,
                        previewTitle = preview?.name.orEmpty(),
                        shared = shared,
                        previewScheme = if (widgetDark) darkColorSchemeFor(colorTheme) else lightColorSchemeFor(colorTheme),
                        previewLines = preview?.let { data ->
                            WidgetLines.build(
                                data.groups, data.grouping, data.aisleOrder, data.missingUids, current,
                                missingTitle = L10n.str(R.string.not_available),
                                trolleyTitle = L10n.str(R.string.trolley),
                                categoryTitle = ::displayCategoryName
                            )
                        }.orEmpty(),
                        onChange = { changed ->
                            style = changed
                            lifecycleScope.launch { apply(glanceId, changed) }
                        },
                        onDone = { finish() }
                    )
                }
            }
        }
    }

    private suspend fun apply(glanceId: GlanceId, style: WidgetStyle) {
        updateAppWidgetState(this, glanceId) { prefs -> style.writeTo(prefs) }
        ShoppingListWidget().update(this, glanceId)
    }

    private data class PreviewData(
        val name: String,
        val groups: List<ShoppingListGroup>,
        val grouping: ShoppingGrouping,
        val aisleOrder: List<String>,
        val missingUids: Set<String>
    )

    companion object {
        fun intent(context: Context, appWidgetId: Int): Intent =
            Intent(context, WidgetSettingsActivity::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                // One task per widget, so the gear of another widget does not reuse this screen.
                .setData("miga-widget://settings/$appWidgetId".toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }
}

/** The settings with their preview; internal so the website screenshots can draw it (StoreShotsTest). */
@Composable
internal fun WidgetSettingsScreen(
    style: WidgetStyle,
    lists: List<ShoppingListInfo>,
    previewTitle: String,
    shared: Boolean,
    previewScheme: ColorScheme,
    previewLines: List<WidgetLine>,
    onChange: (WidgetStyle) -> Unit,
    onDone: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(300.dp)
                .background(Brush.verticalGradient(listOf(Color(0xFF3A6EA5), Color(0xFF8DB3D9))))
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            WidgetPreview(style, previewScheme, previewLines, previewTitle, shared)
        }
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(L10n.str(R.string.widget_settings), style = MaterialTheme.typography.titleLarge)
            Column {
                Text(L10n.str(R.string.widget_list), style = MaterialTheme.typography.titleSmall)
                ListOption(L10n.str(R.string.widget_list_open_in_app), style.listUid == null) { onChange(style.copy(listUid = null)) }
                lists.forEach { list ->
                    ListOption(list.name, style.listUid == list.uid) { onChange(style.copy(listUid = list.uid)) }
                }
                if (shared) {
                    Text(L10n.str(R.string.widget_lists_shared), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Choice(
                L10n.str(R.string.widget_background),
                listOf(WidgetTheme.APP to L10n.str(R.string.widget_follow_app), WidgetTheme.LIGHT to L10n.str(R.string.light), WidgetTheme.DARK to L10n.str(R.string.dark)),
                style.theme
            ) { onChange(style.copy(theme = it)) }
            Column {
                Text("${L10n.str(R.string.widget_opacity)}: ${style.opacity} %", style = MaterialTheme.typography.titleSmall)
                val opacity = rememberSliderState(style.opacity.toFloat(), 9, 0f..100f)
                Slider(
                    state = opacity,
                    onValueChange = {
                        opacity.value = it
                        onChange(style.copy(opacity = ((it / 10).roundToInt() * 10).coerceIn(0, 100)))
                    }
                )
            }
            Choice(
                L10n.str(R.string.cook_text_size),
                listOf(WidgetTextSize.SMALL to L10n.str(R.string.widget_text_small), WidgetTextSize.NORMAL to L10n.str(R.string.widget_text_normal), WidgetTextSize.LARGE to L10n.str(R.string.widget_text_large)),
                style.textSize
            ) { onChange(style.copy(textSize = it)) }
            Choice(
                L10n.str(R.string.group_list),
                listOf(WidgetGrouping.APP to L10n.str(R.string.widget_as_in_app), WidgetGrouping.CATEGORIES to L10n.str(R.string.by_category), WidgetGrouping.NONE to L10n.str(R.string.ungrouped)),
                style.grouping
            ) { onChange(style.copy(grouping = it)) }
            Text(L10n.str(R.string.widget_grouping_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Toggle(L10n.str(R.string.widget_show_icons), style.icons) { onChange(style.copy(icons = it)) }
            Toggle(L10n.str(R.string.widget_show_trolley), style.showTrolley) { onChange(style.copy(showTrolley = it)) }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.End) {
            Button(onClick = onDone) { Text(L10n.str(R.string.widget_done)) }
        }
    }
}

@Composable
private fun <T> Choice(title: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 6.dp))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, (value, label) ->
                SegmentedButton(
                    selected = value == selected,
                    onClick = { onSelect(value) },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size)
                ) { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

@Composable
private fun ListOption(title: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
    ) {
        RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(end = 8.dp, top = 10.dp, bottom = 10.dp))
        Text(title, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun Toggle(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun PreviewButton(icon: Int, background: Color, tint: Color) {
    Box(modifier = Modifier.size(40.dp).clip(CircleShape).background(background), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
    }
}

/** A look-alike of the widget with the current list, drawn with Compose. */
@Composable
private fun WidgetPreview(style: WidgetStyle, scheme: ColorScheme, lines: List<WidgetLine>, title: String, shared: Boolean) {
    val scale = style.textSize.scale
    Column(
        modifier = Modifier
            .width(260.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(scheme.background.copy(alpha = style.opacity / 100f))
            .padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp)
    ) {
        val buttonAlpha = 0.45f + 0.55f * style.opacity / 100f
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = (16 * scale).sp, maxLines = 1, color = scheme.onBackground)
                val pending = lines.count { it is WidgetLine.Item && !it.checked }
                val left = if (pending == 0) L10n.str(R.string.nothing_left_to_buy) else L10n.plural(R.plurals.x_left, pending)
                Text(
                    if (shared) "👥 ${L10n.str(R.string.widget_shared)} · $left" else left,
                    fontSize = (12 * scale).sp,
                    maxLines = 1,
                    color = scheme.onSurfaceVariant
                )
            }
            PreviewButton(AndroidR.drawable.ic_widget_settings, scheme.surfaceVariant.copy(alpha = buttonAlpha), scheme.onSurfaceVariant)
            Spacer(Modifier.width(8.dp))
            PreviewButton(AndroidR.drawable.ic_widget_add, scheme.primaryContainer.copy(alpha = buttonAlpha), scheme.onPrimaryContainer)
        }
        if (lines.isEmpty()) {
            Text("🛒  " + L10n.str(R.string.widget_list_empty), fontSize = (14 * scale).sp, color = scheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
        }
        lines.take(7).forEach { line ->
            when (line) {
                is WidgetLine.Header -> Text(
                    listOfNotNull(line.emoji, line.title).joinToString(" "),
                    fontWeight = FontWeight.Bold,
                    fontSize = (13 * scale).sp,
                    maxLines = 1,
                    color = if (line.kind == HeaderKind.CATEGORY) scheme.primary else scheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                )
                is WidgetLine.Item -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                    Icon(
                        if (line.checked) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                        contentDescription = null,
                        tint = if (line.checked) scheme.primary else scheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    if (style.icons) {
                        Text(line.emoji.orEmpty(), fontSize = (16 * scale).sp, modifier = Modifier.width((28 * scale).dp))
                    }
                    Text(
                        line.label,
                        fontSize = (15 * scale).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (line.checked || line.missing) scheme.onSurfaceVariant else scheme.onBackground,
                        textDecoration = if (line.checked) TextDecoration.LineThrough else TextDecoration.None
                    )
                }
            }
        }
    }
}
