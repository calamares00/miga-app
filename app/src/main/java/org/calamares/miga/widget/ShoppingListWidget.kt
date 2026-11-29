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
import org.calamares.miga.data.model.ShoppingSections
import org.calamares.miga.data.model.formatIngredientText
import org.calamares.miga.data.repository.ShoppingChangeSignal
import org.calamares.miga.data.share.ShoppingIntents
import org.calamares.miga.ui.theme.darkColorSchemeFor
import org.calamares.miga.ui.theme.lightColorSchemeFor

/** Most rows the widget lists; the rest is in the app. */
private const val MAX_ROWS = 100

/** What the list widget shows, read once per refresh. */
private data class WidgetList(
    val locked: Boolean,
    val name: String,
    val pendingCount: Int,
    val rows: List<WidgetRow>
)

private data class WidgetRow(val id: Long, val label: String, val checked: Boolean)

/**
 * Home screen widget with the current list: tick items without opening the app, add with the +
 * button (QuickAddActivity) and open the list with the title. It follows the list's grouping and
 * supermarket order; with the app lock on it shows nothing of the list.
 */
class ShoppingListWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as MigaApp
        val settings = app.settingsRepository
        // Read once so the first frame is right, then followed live while the widget's session
        // lasts: an update to a running session only recomposes it, it does not call this again.
        val initialTheme = settings.observeColorTheme().first()
        val initialList = observe(app).first()
        provideContent {
            val colorTheme by remember { settings.observeColorTheme() }.collectAsState(initialTheme)
            val list by remember { observe(app) }.collectAsState(initialList)
            GlanceTheme(colors = ColorProviders(light = lightColorSchemeFor(colorTheme), dark = darkColorSchemeFor(colorTheme))) {
                Content(context, list)
            }
        }
    }

    /** The widget's content, following the list, its grouping and the app lock. */
    private fun observe(app: MigaApp): Flow<WidgetList> {
        val settings = app.settingsRepository
        val shopping = app.repository.shopping
        val name = combine(settings.observeShoppingListUid(), shopping.observeShoppingLists()) { uid, lists ->
            lists.firstOrNull { it.uid == uid }?.name ?: L10n.str(R.string.shopping)
        }
        val store = combine(settings.observeShoppingStoreId(), shopping.observeShoppingStores()) { id, stores -> stores.firstOrNull { it.id == id } }
        val sections = combine(shopping.observeShoppingList(), settings.observeShoppingGrouping(), store, settings.observeShoppingMissing()) { groups, grouping, selected, missing ->
            ShoppingSections.of(groups, grouping, selected?.aisleOrder.orEmpty(), missing)
        }
        return combine(name, settings.observeBiometricLockEnabled(), sections) { listName, locked, current ->
            if (locked) {
                WidgetList(locked = true, name = listName, pendingCount = 0, rows = emptyList())
            } else {
                val rows = (current.pending.flatMap { it.items } + current.missing + current.cart)
                    .take(MAX_ROWS)
                    .map { WidgetRow(it.id, formatIngredientText(it.name, it.quantity, it.unit), it.checked) }
                WidgetList(locked = false, name = listName, pendingCount = current.pendingCount + current.missing.size, rows = rows)
            }
        }.distinctUntilChanged()
    }

    @Composable
    private fun Content(context: Context, list: WidgetList) {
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
                .background(GlanceTheme.colors.background)
                .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
        ) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = GlanceModifier.defaultWeight().clickable(openList)) {
                    Text(
                        text = list.name,
                        maxLines = 1,
                        style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 16.sp, color = GlanceTheme.colors.onBackground)
                    )
                    if (!list.locked) {
                        Text(
                            text = if (list.pendingCount == 0) L10n.str(R.string.nothing_left_to_buy) else L10n.plural(R.plurals.x_left, list.pendingCount),
                            style = TextStyle(fontSize = 12.sp, color = GlanceTheme.colors.onSurfaceVariant)
                        )
                    }
                }
                CircleIconButton(
                    imageProvider = ImageProvider(R.drawable.ic_widget_add),
                    contentDescription = L10n.str(R.string.widget_shopping_label),
                    onClick = actionStartActivity(
                        Intent(context, QuickAddActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    )
                )
            }
            when {
                list.locked -> Message(L10n.str(R.string.unlock_miga_to_see_list), GlanceModifier.clickable(openList))
                list.rows.isEmpty() -> Message(L10n.str(R.string.list_is_empty_tap_add), GlanceModifier.clickable(openList))
                else -> LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                    items(list.rows, itemId = { it.id }) { row ->
                        CheckBox(
                            checked = row.checked,
                            onCheckedChange = actionRunCallback<ToggleShoppingItemAction>(
                                actionParametersOf(ToggleShoppingItemAction.ItemId to row.id, ToggleShoppingItemAction.Checked to !row.checked)
                            ),
                            text = row.label,
                            maxLines = 2,
                            style = TextStyle(
                                fontSize = 15.sp,
                                color = if (row.checked) GlanceTheme.colors.onSurfaceVariant else GlanceTheme.colors.onBackground,
                                textDecoration = if (row.checked) TextDecoration.LineThrough else TextDecoration.None
                            ),
                            modifier = GlanceModifier.fillMaxWidth().padding(vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun Message(text: String, modifier: GlanceModifier) {
        Text(
            text = text,
            style = TextStyle(fontSize = 14.sp, color = GlanceTheme.colors.onSurfaceVariant),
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
                settings.observeColorTheme().drop(1).map { }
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
