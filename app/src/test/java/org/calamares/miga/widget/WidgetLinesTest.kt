package org.calamares.miga.widget

import org.calamares.miga.data.model.ShoppingGrouping
import org.calamares.miga.data.model.ShoppingListGroup
import org.calamares.miga.data.model.ShoppingListItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetLinesTest {

    private var nextId = 1L

    private fun item(name: String, category: String, checked: Boolean = false, createdAt: Long = 0L): ShoppingListItem {
        val id = nextId++
        return ShoppingListItem(id = id, name = name, quantity = null, unit = null, checked = checked, categoryName = category, uid = "u$id", createdAt = createdAt)
    }

    private val tomatoes = item("Tomates", "Verduras", createdAt = 30)
    private val milk = item("Leche", "Lácteos", createdAt = 10)
    private val bread = item("Pan", "Panadería", checked = true, createdAt = 5)
    private val groups = listOf(
        ShoppingListGroup("Lácteos", listOf(milk)),
        ShoppingListGroup("Panadería", listOf(bread)),
        ShoppingListGroup("Verduras", listOf(tomatoes))
    )

    private fun build(style: WidgetStyle, appGrouping: ShoppingGrouping = ShoppingGrouping.CATEGORIES, aisles: List<String> = emptyList(), missing: Set<String> = emptySet()) =
        WidgetLines.build(groups, appGrouping, aisles, missing, style, missingTitle = "Missing", trolleyTitle = "Trolley")

    private fun titles(lines: List<WidgetLine>) = lines.map {
        when (it) {
            is WidgetLine.Header -> "# ${it.title}"
            is WidgetLine.Item -> it.label
        }
    }

    @Test
    fun `by category has a header per category and the trolley at the end`() {
        assertEquals(listOf("# Lácteos", "Leche", "# Verduras", "Tomates", "# Trolley", "Pan"), titles(build(WidgetStyle(grouping = WidgetGrouping.CATEGORIES))))
    }

    @Test
    fun `categories follow the supermarket aisles`() {
        val lines = build(WidgetStyle(grouping = WidgetGrouping.CATEGORIES), aisles = listOf("Verduras", "Lácteos"))
        assertEquals(listOf("# Verduras", "Tomates", "# Lácteos", "Leche", "# Trolley", "Pan"), titles(lines))
    }

    @Test
    fun `ungrouped has no category headers even with a supermarket`() {
        val lines = build(WidgetStyle(grouping = WidgetGrouping.NONE), aisles = listOf("Verduras", "Lácteos"))
        assertEquals(listOf("Leche", "Tomates", "# Trolley", "Pan"), titles(lines))
    }

    @Test
    fun `like the app follows the list grouping`() {
        assertEquals(listOf("Leche", "Tomates", "# Trolley", "Pan"), titles(build(WidgetStyle(), appGrouping = ShoppingGrouping.NONE)))
    }

    @Test
    fun `trolley can be hidden and missing items get their own section`() {
        val lines = build(WidgetStyle(grouping = WidgetGrouping.NONE, showTrolley = false), missing = setOf(milk.uid))
        assertEquals(listOf("Tomates", "# Missing", "Leche"), titles(lines))
        assertTrue((lines.last() as WidgetLine.Item).missing)
    }

    @Test
    fun `icons can be turned off`() {
        val withIcons = build(WidgetStyle())
        assertNotNull(withIcons.filterIsInstance<WidgetLine.Item>().first().emoji)
        val plain = build(WidgetStyle(icons = false))
        assertTrue(plain.all { (it as? WidgetLine.Item)?.emoji == null && (it as? WidgetLine.Header)?.emoji == null })
    }

    @Test
    fun `header keys never clash with item ids`() {
        val lines = build(WidgetStyle(grouping = WidgetGrouping.CATEGORIES))
        assertEquals(lines.size, lines.map { it.key }.toSet().size)
        assertNull(lines.filterIsInstance<WidgetLine.Header>().firstOrNull { it.key >= 0 })
    }

    @Test
    fun `widget list is its own choice while it exists, else the app's`() {
        val lists = listOf("main", "party")
        assertEquals("party", widgetListUid("party", lists, appListUid = "main"))
        assertEquals("main", widgetListUid(null, lists, appListUid = "main"))
        assertEquals("main", widgetListUid("deleted", lists, appListUid = "main"))
    }

    @Test
    fun `chosen list is kept in the widget state`() {
        val prefs = androidx.datastore.preferences.core.mutablePreferencesOf()
        WidgetStyle(listUid = "party", opacity = 60).writeTo(prefs)
        assertEquals(WidgetStyle(listUid = "party", opacity = 60), WidgetStyle.from(prefs))
        WidgetStyle(listUid = null).writeTo(prefs)
        assertNull(WidgetStyle.from(prefs).listUid)
    }

    @Test
    fun `items with no icon of their own get none instead of the generic trolley`() {
        val lines = WidgetLines.build(
            listOf(ShoppingListGroup("Sin categoría", listOf(item("Velas", "Sin categoría"), item("Turrón", "Sin categoría")))),
            ShoppingGrouping.NONE, emptyList(), emptySet(), WidgetStyle(), missingTitle = "Missing", trolleyTitle = "Trolley"
        ).filterIsInstance<WidgetLine.Item>()
        assertEquals(listOf(null, "🍬"), lines.map { it.emoji })
    }
}
