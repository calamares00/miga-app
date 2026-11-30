package org.calamares.miga.widget

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import org.calamares.miga.data.model.ShoppingGrouping
import org.calamares.miga.data.model.ShoppingListGroup
import org.calamares.miga.data.model.ShoppingListItem
import org.calamares.miga.data.model.ShoppingSections
import org.calamares.miga.data.model.ShoppingVisuals
import org.calamares.miga.data.model.formatIngredientText

/** Light or dark background of a list widget; [APP] follows the app's theme setting. */
enum class WidgetTheme(val key: String) {
    APP("app"), LIGHT("light"), DARK("dark");

    companion object {
        fun fromKey(key: String?) = entries.firstOrNull { it.key == key } ?: APP
    }
}

/** How a list widget groups the items; [APP] follows the list's own setting and supermarket. */
enum class WidgetGrouping(val key: String) {
    APP("app"), CATEGORIES("categories"), NONE("none");

    companion object {
        fun fromKey(key: String?) = entries.firstOrNull { it.key == key } ?: APP
    }
}

enum class WidgetTextSize(val key: String, val scale: Float) {
    SMALL("small", 0.87f), NORMAL("normal", 1f), LARGE("large", 1.2f);

    companion object {
        fun fromKey(key: String?) = entries.firstOrNull { it.key == key } ?: NORMAL
    }
}

/**
 * The settings of one list widget, chosen in [WidgetSettingsActivity] and kept in that widget's
 * Glance state, so two widgets can show different lists and look different.
 */
data class WidgetStyle(
    /** List shown; null follows the list open in the app. */
    val listUid: String? = null,
    val theme: WidgetTheme = WidgetTheme.APP,
    /** Background opacity, 0 to 100. */
    val opacity: Int = 100,
    val textSize: WidgetTextSize = WidgetTextSize.NORMAL,
    val icons: Boolean = true,
    val grouping: WidgetGrouping = WidgetGrouping.APP,
    /** Ticked items at the end, struck through. */
    val showTrolley: Boolean = true
) {
    fun writeTo(prefs: MutablePreferences) {
        if (listUid == null) prefs.remove(LIST) else prefs[LIST] = listUid
        prefs[THEME] = theme.key
        prefs[OPACITY] = opacity
        prefs[TEXT_SIZE] = textSize.key
        prefs[ICONS] = icons
        prefs[GROUPING] = grouping.key
        prefs[TROLLEY] = showTrolley
    }

    companion object {
        private val LIST = stringPreferencesKey("listUid")
        private val THEME = stringPreferencesKey("theme")
        private val OPACITY = intPreferencesKey("opacity")
        private val TEXT_SIZE = stringPreferencesKey("textSize")
        private val ICONS = booleanPreferencesKey("icons")
        private val GROUPING = stringPreferencesKey("grouping")
        private val TROLLEY = booleanPreferencesKey("trolley")

        fun from(prefs: Preferences?): WidgetStyle {
            if (prefs == null) return WidgetStyle()
            return WidgetStyle(
                listUid = prefs[LIST],
                theme = WidgetTheme.fromKey(prefs[THEME]),
                opacity = (prefs[OPACITY] ?: 100).coerceIn(0, 100),
                textSize = WidgetTextSize.fromKey(prefs[TEXT_SIZE]),
                icons = prefs[ICONS] ?: true,
                grouping = WidgetGrouping.fromKey(prefs[GROUPING]),
                showTrolley = prefs[TROLLEY] ?: true
            )
        }
    }
}

/** The list a widget shows: its own choice while that list exists, else the one open in the app. */
fun widgetListUid(chosen: String?, existing: List<String>, appListUid: String): String =
    chosen?.takeIf { it in existing } ?: appListUid

/** A line of the widget list: a section header or an item. */
sealed interface WidgetLine {
    val key: Long

    data class Header(override val key: Long, val emoji: String?, val title: String, val kind: HeaderKind) : WidgetLine
    data class Item(override val key: Long, val emoji: String?, val label: String, val checked: Boolean, val missing: Boolean) : WidgetLine
}

enum class HeaderKind { CATEGORY, MISSING, TROLLEY }

/** Pure: the widget's lines for a list, a style and the app's grouping. Unit tested. */
object WidgetLines {

    /** Most items listed; the rest is in the app. */
    const val MAX_ITEMS = 100

    fun build(
        groups: List<ShoppingListGroup>,
        appGrouping: ShoppingGrouping,
        aisleOrder: List<String>,
        missingUids: Set<String>,
        style: WidgetStyle,
        missingTitle: String,
        trolleyTitle: String,
        categoryTitle: (String) -> String = { it }
    ): List<WidgetLine> {
        val sections = when (style.grouping) {
            WidgetGrouping.APP -> ShoppingSections.of(groups, appGrouping, aisleOrder, missingUids)
            WidgetGrouping.CATEGORIES -> ShoppingSections.of(groups, ShoppingGrouping.CATEGORIES, aisleOrder, missingUids)
            WidgetGrouping.NONE -> ShoppingSections.of(groups, ShoppingGrouping.NONE, emptyList(), missingUids)
        }
        val lines = mutableListOf<WidgetLine>()
        var items = 0
        var headerKey = -1L
        fun header(emoji: String?, title: String, kind: HeaderKind) {
            lines += WidgetLine.Header(headerKey--, emoji?.takeIf { style.icons }, title, kind)
        }
        fun add(list: List<ShoppingListItem>, missing: Boolean) {
            for (item in list) {
                if (items >= MAX_ITEMS) return
                items++
                lines += WidgetLine.Item(
                    key = item.id,
                    emoji = if (style.icons) ShoppingVisuals.itemEmojiOrNull(item.name, item.categoryName) else null,
                    label = formatIngredientText(item.name, item.quantity, item.unit),
                    checked = item.checked,
                    missing = missing
                )
            }
        }
        val grouped = sections.pending.size > 1 || sections.pending.singleOrNull()?.categoryName?.let { it != ShoppingSections.UNGROUPED } == true
        for (group in sections.pending) {
            if (grouped) header(ShoppingVisuals.categoryStyle(group.categoryName).emoji, categoryTitle(group.categoryName), HeaderKind.CATEGORY)
            add(group.items, missing = false)
        }
        if (sections.missing.isNotEmpty()) {
            header("🚫", missingTitle, HeaderKind.MISSING)
            add(sections.missing, missing = true)
        }
        if (style.showTrolley && sections.cart.isNotEmpty()) {
            header("🛒", trolleyTitle, HeaderKind.TROLLEY)
            add(sections.cart, missing = false)
        }
        // Headers left with no items under them (the limit was reached) are dropped.
        return lines.filterIndexed { i, line -> line !is WidgetLine.Header || lines.getOrNull(i + 1) is WidgetLine.Item }
    }
}
