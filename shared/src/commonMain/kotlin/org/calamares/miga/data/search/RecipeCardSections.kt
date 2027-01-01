package org.calamares.miga.data.search

import org.calamares.miga.data.export.IngredientDto
import org.calamares.miga.data.export.IngredientGroupDto

/**
 * The sections of a recipe's ingredient list ("Para la salsa"), read from the recipe card that
 * the page shows. schema.org gives the ingredients as one flat list, so a recipe with a sauce or a
 * marinade would repeat "salt" or "soy sauce" without saying what each one is for. Recipe card
 * plugins (WP Recipe Maker, WPZOOM, Tasty Recipes, Mediavine Create) write the sections in the
 * page: their headings are matched to the schema.org list by position, and only when the card has
 * exactly as many ingredients as that list.
 */
object RecipeCardSections {

    /** Where a recipe card's ingredient list starts, and where its steps start. */
    private val CARD_START = Regex(
        """(?i)class="[^"]*\b(?:wprm-recipe-ingredients-container|recipe-card-ingredients|tasty-recipes-ingredients|mv-create-ingredients)\b"""
    )
    private val CARD_END = Regex(
        """(?i)class="[^"]*\b(?:wprm-recipe-instructions-container|recipe-card-directions|tasty-recipes-instructions|mv-create-instructions)\b"""
    )
    private const val MAX_CARD_CHARS = 60_000

    /** A heading, or a list item (WPZOOM writes its section titles as items with a "group" class). */
    private val ELEMENT = Regex("""(?is)<(h[2-6])\b([^>]*)>(.*?)</\1>|<li\b([^>]*)>(.*?)</li>""")
    private val GROUP_CLASS = Regex("""(?i)class="[^"]*group""")

    /** The card's own title ("Ingredientes"), not a section. */
    private val LIST_TITLES = setOf("ingredientes", "ingredients", "ingrédients", "ingredienti", "zutaten")

    fun ingredientGroups(html: String, ingredients: List<IngredientDto>): List<IngredientGroupDto>? {
        val start = CARD_START.find(html)?.range?.first ?: return null
        val end = CARD_END.find(html, start)?.range?.first ?: minOf(html.length, start + MAX_CARD_CHARS)
        val card = html.substring(start, end)
        // Each section name, by the index of the first ingredient after it.
        val sectionAt = mutableMapOf<Int, String>()
        var count = 0
        ELEMENT.findAll(card).forEach { match ->
            val heading = match.groups[1] != null
            val attributes = if (heading) match.groupValues[2] else match.groupValues[4]
            val body = if (heading) match.groupValues[3] else match.groupValues[5]
            if (heading || GROUP_CLASS.containsMatchIn(attributes)) {
                val title = clean(body).trimEnd(':', ' ').trim()
                if (title.isNotEmpty() && title.lowercase() !in LIST_TITLES) sectionAt[count] = title
            } else if (clean(body).isNotEmpty()) {
                count++
            }
        }
        // A single title over the whole list ("Para 4 personas") is not a section.
        if (sectionAt.keys.none { it > 0 } || count != ingredients.size) return null
        val groups = mutableListOf<IngredientGroupDto>()
        var name: String? = null
        var current = mutableListOf<IngredientDto>()
        ingredients.forEachIndexed { index, ingredient ->
            sectionAt[index]?.let { title ->
                if (current.isNotEmpty()) groups += IngredientGroupDto(name, current)
                name = title
                current = mutableListOf()
            }
            current += ingredient
        }
        if (current.isNotEmpty()) groups += IngredientGroupDto(name, current)
        return groups
    }

    private fun clean(raw: String): String =
        RecipeUrlFetcher.decodeEntities(raw.replace(Regex("(?is)<[^>]+>"), " ")).replace(Regex("\\s+"), " ").trim()
}
