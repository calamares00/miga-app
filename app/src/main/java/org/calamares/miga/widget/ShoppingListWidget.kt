package org.calamares.miga.widget

import android.content.Context
import android.content.Intent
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
import androidx.glance.appwidget.components.CircleIconButton
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextDecoration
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import org.calamares.miga.L10n
import org.calamares.miga.MainActivity
import org.calamares.miga.MigaApp
import org.calamares.miga.R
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
    val name: String,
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
        val initial = observe(app).first()
        provideContent {
            val data by remember { observe(app) }.collectAsState(initial)
            val style = WidgetStyle.from(currentState<Preferences>())
            val light = lightColorSchemeFor(data.colorTheme)
            val dark = darkColorSchemeFor(data.colorTheme)
            val theme = if (style.theme == WidgetTheme.APP) {
                when (data.themeMode) {
                    ThemeMode.SYSTEM -> WidgetTheme.APP
                    ThemeMode.LIGHT -> WidgetTheme.LIGHT
                    ThemeMode.DARK -> WidgetTheme.DARK
                }
            } else style.theme
            val day = if (theme == WidgetTheme.DARK) dark else light
            val night = if (theme == WidgetTheme.LIGHT) light else dark
            val alpha = style.opacity / 100f
            val background = ColorProvider(day = day.background.copy(alpha = alpha), night = night.background.copy(alpha = alpha))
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
                Content(context, appWidgetId, data, lines, style, background)
            }
        }
    }

    /** The list, its grouping, supermarket, the app lock and the theme, followed live. */
    private fun observe(app: MigaApp): Flow<WidgetData> {
        val settings = app.settingsRepository
        val shopping = app.repository.shopping
        val name = combine(settings.observeShoppingListUid(), shopping.observeShoppingLists()) { uid, lists ->
            lists.firstOrNull { it.uid == uid }?.name ?: L10n.str(R.string.shopping)
        }
        val aisleOrder = combine(settings.observeShoppingStoreId(), shopping.observeShoppingStores()) { id, stores ->
            stores.firstOrNull { it.id == id }?.aisleOrder.orEmpty()
        }
        val theme = combine(settings.observeThemeMode(), settings.observeColorTheme()) { mode, colors -> mode to colors }
        val list = combine(shopping.observeShoppingList(), settings.observeShoppingGrouping(), aisleOrder, settings.observeShoppingMissing()) { groups, grouping, order, missing ->
            WidgetData(false, "", groups, grouping, order, missing, ThemeMode.SYSTEM, ColorTheme.DEFAULT)
        }
        return combine(name, settings.observeBiometricLockEnabled(), list, theme) { listName, locked, current, (mode, colors) ->
            if (locked) current.copy(locked = true, name = listName, groups = emptyList(), themeMode = mode, colorTheme = colors)
            else current.copy(name = listName, themeMode = mode, colorTheme = colors)
        }.distinctUntilChanged()
    }

    @Composable
    private fun Content(context: Context, appWidgetId: Int, data: WidgetData, lines: List<WidgetLine>, style: WidgetStyle, background: ColorProvider) {
        val scale = style.textSize.scale
        val openList = actionStartActivity(
            Intent(context, MainActivity::class.java)
                .setAction(ShoppingIntents.ACTION_OPEN)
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
                        Text(
                            text = if (pending == 0) L10n.str(R.string.nothing_left_to_buy) else L10n.plural(R.plurals.x_left, pending),
                            style = TextStyle(fontSize = (12 * scale).sp, color = GlanceTheme.colors.onSurfaceVariant)
                        )
                    }
                }
                CircleIconButton(
                    imageProvider = ImageProvider(R.drawable.ic_widget_settings),
                    contentDescription = L10n.str(R.string.widget_settings),
                    backgroundColor = null,
                    contentColor = GlanceTheme.colors.onSurfaceVariant,
                    onClick = actionStartActivity(WidgetSettingsActivity.intent(context, appWidgetId))
                )
                CircleIconButton(
                    imageProvider = ImageProvider(R.drawable.ic_widget_add),
                    contentDescription = L10n.str(R.string.widget_shopping_label),
                    onClick = actionStartActivity(
                        Intent(context, QuickAddActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    )
                )
            }
            when {
                data.locked -> Message(L10n.str(R.string.unlock_miga_to_see_list), scale, GlanceModifier.clickable(openList))
                lines.isEmpty() -> Message(L10n.str(R.string.list_is_empty_tap_add), scale, GlanceModifier.clickable(openList))
                else -> LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                    items(lines, itemId = { it.key }) { line ->
                        when (line) {
                            is WidgetLine.Header -> Header(line, scale)
                            is WidgetLine.Item -> ItemRow(line, scale)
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
    private fun ItemRow(line: WidgetLine.Item, scale: Float) {
        val muted = line.checked || line.missing
        CheckBox(
            checked = line.checked,
            onCheckedChange = actionRunCallback<ToggleShoppingItemAction>(
                actionParametersOf(ToggleShoppingItemAction.ItemId to line.key, ToggleShoppingItemAction.Checked to !line.checked)
            ),
            text = listOfNotNull(line.emoji, line.label).joinToString("  "),
            maxLines = 2,
            style = TextStyle(
                fontSize = (15 * scale).sp,
                color = if (muted) GlanceTheme.colors.onSurfaceVariant else GlanceTheme.colors.onBackground,
                textDecoration = if (line.checked) TextDecoration.LineThrough else TextDecoration.None
            ),
            modifier = GlanceModifier.fillMaxWidth().padding(vertical = 2.dp)
        )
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
                settings.observeThemeMode().drop(1).map { }
            ).collectLatest {
                delay(400) // one refresh for a burst of changes
                refresh(app)
            }
        }
    }

    private suspend fun refresh(context: Context) {
        try {
            if (GlanceAppWidgetManager(context).getGlanceIds(ShoppingListWidget::class.java).isNotEmpty()) {
                ShoppingListWidget().updateAll(context)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A widget that cannot refresh keeps its last content; the app is not affected.
            Log.w("ShoppingWidgets", "Could not refresh the list widget", e)
        }
    }
}
