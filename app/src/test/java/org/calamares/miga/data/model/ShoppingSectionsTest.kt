package org.calamares.miga.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShoppingSectionsTest {

    private var nextId = 1L

    private fun item(name: String, category: String, checked: Boolean = false, createdAt: Long = 0L): ShoppingListItem {
        val id = nextId++
        return ShoppingListItem(id = id, name = name, quantity = null, unit = null, checked = checked, categoryName = category, uid = "u$id", createdAt = createdAt)
    }

    private val tomatoes = item("Tomates", "Verduras", createdAt = 30)
    private val milk = item("Leche", "Lácteos", createdAt = 10)
    private val cheese = item("Queso", "Lácteos", createdAt = 20)
    private val bread = item("Pan", "Panadería", checked = true, createdAt = 5)
    private val groups = listOf(
        ShoppingListGroup("Lácteos", listOf(cheese, milk).sortedBy { it.name }),
        ShoppingListGroup("Panadería", listOf(bread)),
        ShoppingListGroup("Verduras", listOf(tomatoes))
    )

    @Test
    fun `by category keeps the category groups and moves ticked items to the trolley`() {
        val sections = ShoppingSections.of(groups, ShoppingGrouping.CATEGORIES, emptyList(), emptySet())
        assertEquals(listOf("Lácteos", "Verduras"), sections.pending.map { it.categoryName })
        assertEquals(listOf(bread), sections.cart)
        assertEquals(3, sections.pendingCount)
        assertEquals(4, sections.totalCount)
    }

    @Test
    fun `a supermarket sorts the groups by its aisles`() {
        val sections = ShoppingSections.of(groups, ShoppingGrouping.CATEGORIES, listOf("Verduras", "Lácteos"), emptySet())
        assertEquals(listOf("Verduras", "Lácteos"), sections.pending.map { it.categoryName })
    }

    @Test
    fun `ungrouped is a single group in the order items were added`() {
        val sections = ShoppingSections.of(groups, ShoppingGrouping.NONE, emptyList(), emptySet())
        assertEquals(listOf(ShoppingSections.UNGROUPED), sections.pending.map { it.categoryName })
        assertEquals(listOf("Leche", "Queso", "Tomates"), sections.pending.single().items.map { it.name })
    }

    @Test
    fun `a supermarket wins over ungrouped`() {
        val sections = ShoppingSections.of(groups, ShoppingGrouping.NONE, listOf("Verduras"), emptySet())
        assertEquals(listOf("Verduras", "Lácteos"), sections.pending.map { it.categoryName })
    }

    @Test
    fun `missing items leave what is to buy but stay out of the trolley`() {
        val sections = ShoppingSections.of(groups, ShoppingGrouping.CATEGORIES, emptyList(), setOf(cheese.uid, bread.uid))
        assertEquals(listOf(cheese), sections.missing)
        assertEquals(listOf("Leche", "Tomates"), sections.pending.flatMap { it.items }.map { it.name })
        // A ticked item is in the trolley even if it was marked missing before.
        assertEquals(listOf(bread), sections.cart)
        assertEquals(4, sections.totalCount)
    }

    @Test
    fun `empty list`() {
        assertTrue(ShoppingSections.of(emptyList(), ShoppingGrouping.NONE, emptyList(), emptySet()).isEmpty)
    }

    @Test
    fun `usual items are the most used ones not already on the list`() {
        val history = listOf(
            ShoppingSuggestion("Leche", null, null, 9),
            ShoppingSuggestion("Café", null, null, 5),
            ShoppingSuggestion("Huevos", null, null, 7),
            ShoppingSuggestion("Pan", null, null, 4),
            ShoppingSuggestion("Azafrán", null, null, 1)
        )
        // Leche is pending; Pan is in the trolley, so it is offered again.
        assertEquals(listOf("Huevos", "Café", "Pan"), ShoppingSections.usualItems(history, groups).map { it.name })
        assertEquals(listOf("Huevos"), ShoppingSections.usualItems(history, groups, limit = 1).map { it.name })
    }

    @Test
    fun `unknown grouping keys fall back to categories`() {
        assertEquals(ShoppingGrouping.CATEGORIES, ShoppingGrouping.fromKey(null))
        assertEquals(ShoppingGrouping.CATEGORIES, ShoppingGrouping.fromKey("aisles"))
        assertEquals(ShoppingGrouping.NONE, ShoppingGrouping.fromKey("none"))
    }
}
