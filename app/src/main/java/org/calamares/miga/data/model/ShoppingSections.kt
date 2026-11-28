package org.calamares.miga.data.model

/**
 * How the shopping list is grouped. With a supermarket selected, the categories follow its aisle
 * order; [NONE] shows everything in the order it was added.
 */
enum class ShoppingGrouping(val key: String) {
    CATEGORIES("categories"),
    NONE("none");

    companion object {
        fun fromKey(key: String?): ShoppingGrouping = entries.firstOrNull { it.key == key } ?: CATEGORIES
    }
}

/** The list split the way it is shown: what is left to buy, what they didn't have and the trolley. */
data class ShoppingSections(
    /** Items still to buy. Ungrouped lists have a single group with an empty name. */
    val pending: List<ShoppingListGroup>,
    /** Unticked items marked "they didn't have it" during this shop. */
    val missing: List<ShoppingListItem>,
    val cart: List<ShoppingListItem>
) {
    val pendingCount: Int get() = pending.sumOf { it.items.size }
    val totalCount: Int get() = pendingCount + missing.size + cart.size
    val isEmpty: Boolean get() = totalCount == 0

    companion object {
        /** Name of the single group of an ungrouped list (no header is shown for it). */
        const val UNGROUPED = ""

        /**
         * Splits [groups] (the list grouped by category) into sections. [aisleOrder] is the selected
         * supermarket's order (empty for none, which keeps the categories alphabetical); a store
         * always groups by category. [missingUids] are the items marked "they didn't have it".
         */
        fun of(
            groups: List<ShoppingListGroup>,
            grouping: ShoppingGrouping,
            aisleOrder: List<String>,
            missingUids: Set<String>
        ): ShoppingSections {
            val all = groups.flatMap { it.items }
            val pendingItems = all.filter { !it.checked && it.uid !in missingUids }
            val pendingIds = pendingItems.mapTo(HashSet()) { it.id }
            val pending = if (grouping == ShoppingGrouping.NONE && aisleOrder.isEmpty()) {
                if (pendingItems.isEmpty()) emptyList()
                else listOf(ShoppingListGroup(UNGROUPED, pendingItems.sortedWith(compareBy({ it.createdAt }, { it.id }))))
            } else {
                val byCategory = groups
                    .map { group -> ShoppingListGroup(group.categoryName, group.items.filter { it.id in pendingIds }) }
                    .filter { it.items.isNotEmpty() }
                ShoppingAisleOrder.sort(byCategory, aisleOrder)
            }
            return ShoppingSections(
                pending = pending,
                missing = all.filter { !it.checked && it.uid in missingUids }.sortedBy { it.name.lowercase() },
                cart = all.filter { it.checked }.sortedBy { it.name.lowercase() }
            )
        }

        /**
         * "Usual items": the most used entries of the history that are not already pending in the
         * list, at most [limit].
         */
        fun usualItems(history: List<ShoppingSuggestion>, groups: List<ShoppingListGroup>, limit: Int = 8): List<ShoppingSuggestion> {
            val pending = groups.flatMap { it.items }.filter { !it.checked }.map { it.name.trim().lowercase() }.toSet()
            return history
                .filter { it.uses >= 2 && it.name.trim().lowercase() !in pending }
                .sortedWith(compareByDescending<ShoppingSuggestion> { it.uses }.thenBy { it.name.lowercase() })
                .take(limit)
        }
    }
}
