package org.calamares.miga.widget

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.ImageProvider
import androidx.glance.currentState
import androidx.glance.color.ColorProvider
import androidx.glance.unit.ColorProvider
import androidx.datastore.preferences.core.Preferences
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.CheckBox
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.ColorFilter
import androidx.glance.Image
import androidx.glance.action.Action
import androidx.glance.appwidget.CheckboxDefaults
import androidx.glance.layout.Box
import androidx.glance.layout.Spacer
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.material3.ColorProviders
import androidx.compose.material3.ColorScheme
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import org.calamares.miga.L10n
import org.calamares.miga.MainActivity
import org.calamares.miga.MigaApp
import org.calamares.miga.R
import org.calamares.miga.android.R as AndroidR
import org.calamares.miga.data.model.ColorTheme
import org.calamares.miga.data.model.ShoppingGrouping
import org.calamares.miga.data.model.ShoppingListGroup
import org.calamares.miga.data.model.ThemeMode
import org.calamares.miga.data.model.displayCategoryName
import org.calamares.miga.data.repository.ShoppingChangeSignal
import org.calamares.miga.data.share.ShoppingIntents
import org.calamares.miga.ui.theme.darkColorSchemeFor
import org.calamares.miga.ui.theme.lightColorSchemeFor

/** What the list widget shows, before its own style is applied. */
private data class WidgetData(
    val locked: Boolean,
    /** The list shown (see [widgetListUid]) and its name. */
    val listUid: String,
    val name: String,
    /** The lists are shared through a sync server. */
    val shared: Boolean,
    val groups: List<ShoppingListGroup>,
    val appGrouping: ShoppingGrouping,
    val aisleOrder: List<String>,
    val missingUids: Set<String>,
    val themeMode: ThemeMode,
    val colorTheme: ColorTheme
)

/**
 * Home screen widget with the current list: tick items without opening the app, add with the +
 * button (QuickAddActivity), open the list with the title and change its look with the gear
 * ([WidgetSettingsActivity], also the launcher's "widget settings"). Each widget keeps its own
 * [WidgetStyle] in its Glance state. With the app lock on it shows nothing of the list.
 */
class ShoppingListWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as MigaApp
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        // Read once so the first frame is right, then followed live while the widget's session
        // lasts: an update to a running session only recomposes it, it does not call this again.
        val initialStyle = WidgetStyle.from(getAppWidgetState<Preferences>(context, PreferencesGlanceStateDefinition, id))
        val initial = observe(app, initialStyle.listUid).first()
        provideContent {
            val style = WidgetStyle.from(currentState<Preferences>())
            val data by remember(style.listUid) { observe(app, style.listUid) }.collectAsState(initial)
            val (day, night) = widgetColorSchemes(style.theme, data.themeMode, data.colorTheme)
            val alpha = style.opacity / 100f
            val background = ColorProvider(day = day.background.copy(alpha = alpha), night = night.background.copy(alpha = alpha))
            // Tonal buttons that stay a bit more solid than the background, so they read over the
            // wallpaper without the dark blot a full-colour button makes on a see-through widget.
            val buttonAlpha = 0.45f + 0.55f * alpha
            val buttons = WidgetButtonColors(
                add = ColorProvider(day = day.primaryContainer.copy(alpha = buttonAlpha), night = night.primaryContainer.copy(alpha = buttonAlpha)),
                settings = ColorProvider(day = day.surfaceVariant.copy(alpha = buttonAlpha), night = night.surfaceVariant.copy(alpha = buttonAlpha))
            )
            val lines = remember(data, style) {
                if (data.locked) emptyList()
                else WidgetLines.build(
                    data.groups, data.appGrouping, data.aisleOrder, data.missingUids, style,
                    missingTitle = L10n.str(R.string.not_available),
                    trolleyTitle = L10n.str(R.string.trolley),
                    categoryTitle = ::displayCategoryName
                )
            }
            GlanceTheme(colors = ColorProviders(light = day, dark = night)) {
                Content(context, appWidgetId, data, lines, style, background, buttons)
            }
        }
    }

    /**
     * The list [chosenList] (or the one open in the app), its grouping, supermarket, sharing, the
     * app lock and the theme, followed live.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observe(app: MigaApp, chosenList: String?): Flow<WidgetData> {
        val settings = app.settingsRepository
        val shopping = app.repository.shopping
        val target = combine(settings.observeShoppingListUid(), shopping.observeShoppingLists()) { appUid, lists ->
            val uid = widgetListUid(chosenList, lists.map { it.uid }, appUid)
            uid to (lists.firstOrNull { it.uid == uid }?.name ?: L10n.str(R.string.shopping))
        }.distinctUntilChanged()
        val groups = target.flatMapLatest { (uid, _) -> shopping.observeShoppingGroups(uid) }
        val aisleOrder = combine(settings.observeShoppingStoreId(), shopping.observeShoppingStores()) { id, stores ->
            stores.firstOrNull { it.id == id }?.aisleOrder.orEmpty()
        }
        val theme = combine(settings.observeThemeMode(), settings.observeColorTheme()) { mode, colors -> mode to colors }
        val list = combine(groups, settings.observeShoppingGrouping(), aisleOrder, settings.observeShoppingMissing()) { items, grouping, order, missing ->
            WidgetData(false, "", "", false, items, grouping, order, missing, ThemeMode.SYSTEM, ColorTheme.DEFAULT)
        }
        val lock = combine(settings.observeBiometricLockEnabled(), shopping.observeShoppingShared()) { locked, shared -> locked to shared }
        return combine(target, lock, list, theme) { (uid, listName), (locked, shared), current, (mode, colors) ->
            current.copy(
                locked = locked,
                listUid = uid,
                name = listName,
                shared = shared,
                groups = if (locked) emptyList() else current.groups,
                themeMode = mode,
                colorTheme = colors
            )
        }.distinctUntilChanged()
    }

    @Composable
    private fun Content(context: Context, appWidgetId: Int, data: WidgetData, lines: List<WidgetLine>, style: WidgetStyle, background: ColorProvider, buttons: WidgetButtonColors) {
        val scale = style.textSize.scale
        val openList = actionStartActivity(
            Intent(context, MainActivity::class.java)
                .setAction(ShoppingIntents.ACTION_OPEN)
                // The data keeps the intents of widgets showing different lists apart.
                .setData("miga-widget://list/${data.listUid}".toUri())
                .putExtra(ShoppingIntents.EXTRA_LIST_UID, data.listUid)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .cornerRadius(24.dp)
                .background(background)
                .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
        ) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = GlanceModifier.defaultWeight().clickable(openList)) {
                    Text(
                        text = data.name,
                        maxLines = 1,
                        style = TextStyle(fontWeight = FontWeight.Bold, fontSize = (16 * scale).sp, color = GlanceTheme.colors.onBackground)
                    )
                    if (!data.locked) {
                        val pending = lines.count { it is WidgetLine.Item && !it.checked }
                        val left = if (pending == 0) L10n.str(R.string.nothing_left_to_buy) else L10n.plural(R.plurals.x_left, pending)
                        Text(
                            text = if (data.shared) "👥 ${L10n.str(R.string.widget_shared)} · $left" else left,
                            maxLines = 1,
                            style = TextStyle(fontSize = (12 * scale).sp, color = GlanceTheme.colors.onSurfaceVariant)
                        )
                    }
                }
                HeaderButton(
                    icon = AndroidR.drawable.ic_widget_settings,
                    description = L10n.str(R.string.widget_settings),
                    background = buttons.settings,
                    tint = GlanceTheme.colors.onSurfaceVariant,
                    onClick = actionStartActivity(WidgetSettingsActivity.intent(context, appWidgetId))
                )
                Spacer(GlanceModifier.width(8.dp))
                HeaderButton(
                    icon = AndroidR.drawable.ic_widget_add,
                    description = L10n.str(R.string.widget_shopping_label),
                    background = buttons.add,
                    tint = GlanceTheme.colors.onPrimaryContainer,
                    onClick = actionStartActivity(QuickAddActivity.intent(context, data.listUid))
                )
            }
            when {
                data.locked -> Message(L10n.str(R.string.unlock_miga_to_see_list), scale, GlanceModifier.clickable(openList))
                lines.isEmpty() -> EmptyList(scale, buttons.add, actionStartActivity(QuickAddActivity.intent(context, data.listUid)))
                else -> LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                    items(lines, itemId = { it.key }) { line ->
                        when (line) {
                            is WidgetLine.Header -> Header(line, scale)
                            is WidgetLine.Item -> ItemRow(line, scale, style.icons)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Header(line: WidgetLine.Header, scale: Float) {
        Text(
            text = listOfNotNull(line.emoji, line.title).joinToString(" "),
            maxLines = 1,
            style = TextStyle(
                fontWeight = FontWeight.Bold,
                fontSize = (13 * scale).sp,
                color = if (line.kind == HeaderKind.CATEGORY) GlanceTheme.colors.primary else GlanceTheme.colors.onSurfaceVariant
            ),
            modifier = GlanceModifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp)
        )
    }

    @Composable
    private fun HeaderButton(icon: Int, description: String, background: ColorProvider, tint: ColorProvider, onClick: Action) {
        Box(
            modifier = GlanceModifier.size(40.dp).cornerRadius(20.dp).background(background).clickable(onClick),
            contentAlignment = Alignment.Center
        ) {
            Image(
                provider = ImageProvider(icon),
                contentDescription = description,
                colorFilter = ColorFilter.tint(tint),
                modifier = GlanceModifier.size(22.dp)
            )
        }
    }

    /**
     * Tick box, icon and text in columns, so names line up whether an item has an icon or not; the
     * whole row ticks the item.
     */
    @Composable
    private fun ItemRow(line: WidgetLine.Item, scale: Float, icons: Boolean) {
        val muted = line.checked || line.missing
        val toggle = actionRunCallback<ToggleShoppingItemAction>(
            actionParametersOf(ToggleShoppingItemAction.ItemId to line.key, ToggleShoppingItemAction.Checked to !line.checked)
        )
        Row(
            modifier = GlanceModifier.fillMaxWidth().clickable(toggle),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CheckBox(
                checked = line.checked,
                onCheckedChange = toggle,
                colors = CheckboxDefaults.colors(checkedColor = GlanceTheme.colors.primary, uncheckedColor = GlanceTheme.colors.onSurfaceVariant)
            )
            if (icons) {
                Text(
                    text = line.emoji.orEmpty(),
                    maxLines = 1,
                    style = TextStyle(fontSize = (16 * scale).sp),
                    modifier = GlanceModifier.width((28 * scale).dp)
                )
            }
            Text(
                text = line.label,
                maxLines = 2,
                style = TextStyle(
                    fontSize = (15 * scale).sp,
                    color = if (muted) GlanceTheme.colors.onSurfaceVariant else GlanceTheme.colors.onBackground,
                    textDecoration = if (line.checked) TextDecoration.LineThrough else TextDecoration.None
                ),
                modifier = GlanceModifier.defaultWeight()
            )
        }
    }

    /** An empty list: a picture, a line and the button to add, in the middle of the widget. */
    @Composable
    private fun EmptyList(scale: Float, buttonColor: ColorProvider, add: Action) {
        Column(
            modifier = GlanceModifier.fillMaxSize().padding(bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("🛒", style = TextStyle(fontSize = (32 * scale).sp))
            Text(
                text = L10n.str(R.string.widget_list_empty),
                maxLines = 2,
                style = TextStyle(fontSize = (14 * scale).sp, color = GlanceTheme.colors.onSurfaceVariant, textAlign = TextAlign.Center),
                modifier = GlanceModifier.padding(top = 4.dp, bottom = 10.dp, start = 8.dp, end = 8.dp)
            )
            Row(
                modifier = GlanceModifier.cornerRadius(20.dp).background(buttonColor).clickable(add).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    provider = ImageProvider(AndroidR.drawable.ic_widget_add),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimaryContainer),
                    modifier = GlanceModifier.size(18.dp)
                )
                Spacer(GlanceModifier.width(6.dp))
                Text(
                    L10n.str(R.string.widget_list_add),
                    style = TextStyle(fontWeight = FontWeight.Medium, fontSize = (14 * scale).sp, color = GlanceTheme.colors.onPrimaryContainer)
                )
            }
        }
    }

    @Composable
    private fun Message(text: String, scale: Float, modifier: GlanceModifier) {
        Text(
            text = text,
            style = TextStyle(fontSize = (14 * scale).sp, color = GlanceTheme.colors.onSurfaceVariant),
            modifier = modifier.fillMaxWidth().padding(top = 12.dp, end = 6.dp)
        )
    }
}

/**
 * The colour schemes a widget uses by day and by night: [WidgetTheme.APP] follows the app's theme
 * setting (and the system's when the app does), light and dark are fixed.
 */
internal fun widgetColorSchemes(theme: WidgetTheme, themeMode: ThemeMode, colorTheme: ColorTheme): Pair<ColorScheme, ColorScheme> {
    val light = lightColorSchemeFor(colorTheme)
    val dark = darkColorSchemeFor(colorTheme)
    val chosen = if (theme == WidgetTheme.APP) {
        when (themeMode) {
            ThemeMode.SYSTEM -> WidgetTheme.APP
            ThemeMode.LIGHT -> WidgetTheme.LIGHT
            ThemeMode.DARK -> WidgetTheme.DARK
        }
    } else theme
    return (if (chosen == WidgetTheme.DARK) dark else light) to (if (chosen == WidgetTheme.LIGHT) light else dark)
}

/** Header button backgrounds, from the widget's colours and opacity. */
private data class WidgetButtonColors(val add: ColorProvider, val settings: ColorProvider)

/** Ticks or unticks an item from the widget. */
class ToggleShoppingItemAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[ItemId] ?: return
        val checked = parameters[Checked] ?: return
        (context.applicationContext as MigaApp).repository.shopping.setShoppingListItemChecked(id, checked)
        ShoppingListWidget().update(context, glanceId)
    }

    companion object {
        val ItemId = ActionParameters.Key<Long>("itemId")
        val Checked = ActionParameters.Key<Boolean>("checked")
    }
}

class ShoppingListWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ShoppingListWidget()
}

/** Keeps the list widgets up to date with the lists and the settings that change what they show. */
object ShoppingWidgets {

    fun start(app: MigaApp, scope: CoroutineScope) {
        val settings = app.settingsRepository
        scope.launch {
            merge(
                ShoppingChangeSignal.changes,
                settings.observeShoppingListUid().drop(1).map { },
                settings.observeShoppingStoreId().drop(1).map { },
                settings.observeShoppingGrouping().drop(1).map { },
                settings.observeShoppingMissing().drop(1).map { },
                settings.observeBiometricLockEnabled().drop(1).map { },
                settings.observeColorTheme().drop(1).map { },
                settings.observeThemeMode().drop(1).map { },
                app.repository.shopping.observeShoppingShared().drop(1).map { }
            ).collectLatest {
                delay(400) // one refresh for a burst of changes
                refresh(app)
            }
        }
    }

    private suspend fun refresh(context: Context) {
        try {
            val manager = GlanceAppWidgetManager(context)
            if (manager.getGlanceIds(ShoppingListWidget::class.java).isNotEmpty()) ShoppingListWidget().updateAll(context)
            if (manager.getGlanceIds(QuickAddWidget::class.java).isNotEmpty()) QuickAddWidget().updateAll(context)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A widget that cannot refresh keeps its last content; the app is not affected.
            Log.w("ShoppingWidgets", "Could not refresh the list widget", e)
        }
    }
}
