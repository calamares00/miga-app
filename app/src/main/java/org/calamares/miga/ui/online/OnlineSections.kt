package org.calamares.miga.ui.online

import org.calamares.miga.data.model.UNCATEGORIZED_CATEGORY_LABEL
import org.calamares.miga.data.sync.OnlineRecipeSummaryDto

/** A category of an online book and how many of its recipes match; null [name] for those without one. */
data class OnlineCategory(val name: String?, val count: Int) {
    /** Its name among the collapsed ones, the same a downloaded book uses. */
    val key: String get() = name ?: UNCATEGORIZED_CATEGORY_LABEL
}

/** A category as the list shows it: its title and, unless [collapsed], the recipes loaded so far. */
data class OnlineSection(val category: OnlineCategory, val collapsed: Boolean, val rows: List<OnlineRecipeSummaryDto>)

/** [counts] by category name, in the order of a downloaded book: by name, "No category" last. */
fun onlineCategories(counts: Map<String?, Int>): List<OnlineCategory> =
    counts.map { (name, count) -> OnlineCategory(name, count) }
        .sortedWith(compareBy<OnlineCategory, String?>(nullsLast()) { it.name?.lowercase() }.thenBy { it.name })
