package org.calamares.miga.data.model

/**
 * The aisle (ingredient category) of an item written freely ("leche", "limones"), from the
 * catalogue entries it refers to: the category most of them share. On a tie, entries made "of"
 * something else ("leche de coco", "leche de avena", drinks) count less than the item's own
 * varieties ("leche entera", "leche desnatada", dairy): only the latter decide. Null when it is
 * still a tie or nothing matches. Pure, so it can be unit tested.
 */
object ShoppingCategoryGuess {

    private val OF_SOMETHING = Regex("""\s(de|del|of)\s""", RegexOption.IGNORE_CASE)

    /** [matches]: name and category id of each catalogue entry the item refers to. */
    fun pick(matches: List<Pair<String, Long?>>): Long? =
        mostCommon(matches) ?: mostCommon(matches.filterNot { OF_SOMETHING.containsMatchIn(it.first) })

    private fun mostCommon(matches: List<Pair<String, Long?>>): Long? {
        val counts = matches.groupingBy { it.second }.eachCount()
        val most = counts.values.maxOrNull() ?: return null
        return counts.filterValues { it == most }.keys.singleOrNull()
    }
}
