package org.calamares.miga.data.content

import org.calamares.miga.data.support.symbolsToSpaces
import org.calamares.miga.decomposed
import org.calamares.miga.data.model.ContentItem
import org.calamares.miga.data.model.ContentKind
import org.calamares.miga.data.model.KitchenEquipment
import org.calamares.miga.data.model.RecipeCategories

enum class CleanupAction { MERGE, RENAME, SPLIT, DELETE }

/** A recipe of a category being split and the category it goes to; null to leave it there. */
data class CategoryAssignment(val recipeId: Long, val recipeName: String, val target: String?, val fromAi: Boolean = false)

/** A recipe with a category, as the cleanup needs it to file it elsewhere. */
data class RecipeBrief(val id: Long, val name: String, val categoryId: Long, val ingredients: List<String> = emptyList())

/**
 * One change the cleanup proposes. [items] are the entries it touches: the ones merged (with the
 * [target] they go into), the one renamed, split or deleted. [newName] is the final name of the
 * merged or renamed entry. A split category sends each recipe to its [assignments] target (and
 * gives them [tag]); it is deleted when it ends up empty and is not one of the app's.
 * [recommended] proposals start ticked; [fromAi] ones come from the AI.
 */
data class CleanupProposal(
    val kind: ContentKind,
    val action: CleanupAction,
    val items: List<ContentItem>,
    val target: ContentItem? = null,
    val newName: String? = null,
    val recommended: Boolean = true,
    val fromAi: Boolean = false,
    val assignments: List<CategoryAssignment> = emptyList(),
    val tag: String? = null
) {
    /** Stable across scans, to keep the user's ticks. */
    val key: String = "${kind.name}:${action.name}:${items.map { it.id }.sorted().joinToString(",")}:${target?.id}:$newName"

    /** Recipes (or ingredients) that will show the change. */
    val affected: Int get() = if (action == CleanupAction.SPLIT) assignments.count { it.target != null } else items.sumOf { it.usage }
}

/**
 * Finds what can be tidied in the user's content, without AI and without changing anything:
 * duplicates written differently ("Postre" and "postres", "Airfryer" and "Freidora de aire") to
 * merge, names to write the same way as the rest (categories in plural with a capital letter...) and
 * the user's own entries nothing uses, or kitchen basics listed as equipment, to delete.
 *
 * The entries the app brings are never renamed or deleted; they can be what a duplicate of the
 * user's is merged into. Pure logic, so it can be unit tested.
 */
object ContentCleanup {

    /**
     * @param shoppingNames names on the shopping lists and in the shopping history, lower case:
     *   an ingredient written there is in use even when no recipe has it.
     */
    fun propose(
        content: Map<ContentKind, List<ContentItem>>,
        language: String,
        shoppingNames: Set<String> = emptySet(),
        recipes: List<RecipeBrief> = emptyList()
    ): List<CleanupProposal> =
        content.flatMap { (kind, items) -> proposeFor(kind, items, language, shoppingNames, recipes) }

    private fun proposeFor(kind: ContentKind, items: List<ContentItem>, language: String, shoppingNames: Set<String>, recipes: List<RecipeBrief>): List<CleanupProposal> {
        val proposals = mutableListOf<CleanupProposal>()
        val handled = mutableSetOf<Long>()
        if (kind == ContentKind.CATEGORY) proposals += proposeCategories(items, language, recipes, handled)
        // Basics every kitchen has (knife, pan, mould...) are not equipment, even when recipes have them.
        if (kind == ContentKind.EQUIPMENT) {
            items.filter { !it.isDefault && KitchenEquipment.isObvious(it.name) }.forEach { item ->
                proposals += CleanupProposal(kind, CleanupAction.DELETE, listOf(item))
                handled += item.id
            }
        }

        // 1. Duplicates: grouped, the user's ones go into the app's one or, without one, into the
        // one already written as Miga writes that list (see normalizedName); the most used last.
        duplicateGroups(kind, items.filter { it.id !in handled }, language).forEach { group ->
            val target = group.sortedWith(
                compareByDescending<ContentItem> { it.isDefault }
                    .thenByDescending { it.name == normalizedName(kind, it.name, language) }
                    .thenByDescending { it.usage }
                    .thenBy { it.name }
            ).first()
            val sources = group.filter { it.id != target.id && !it.isDefault }
            if (sources.isEmpty()) return@forEach
            val finalName = if (target.isDefault) target.name else normalizedName(kind, target.name, language)
            proposals += CleanupProposal(kind, CleanupAction.MERGE, listOf(target) + sources, target = target, newName = finalName)
            handled += group.map { it.id }
        }

        items.filter { it.id !in handled && !it.isDefault }.forEach { item ->
            val unused = item.usage == 0 && !(kind == ContentKind.INGREDIENT && item.name.lowercase() in shoppingNames)
            if (unused) {
                // 2. The user's own entries nothing uses.
                proposals += CleanupProposal(kind, CleanupAction.DELETE, listOf(item))
            } else {
                // 3. Names written differently from the rest.
                val normalized = normalizedName(kind, item.name, language)
                if (normalized != item.name && items.none { it.id != item.id && it.name.equals(normalized, ignoreCase = true) }) {
                    proposals += CleanupProposal(kind, CleanupAction.RENAME, listOf(item), newName = normalized)
                }
            }
        }
        return proposals
    }

    /**
     * Recipe categories against the app's ([RecipeCategories]): the user's that mean one of them
     * ("Tartas", "Smoothies") go into it, or take its name when it does not exist; those mixing
     * kinds of dish ("Platos principales", "Arroces y pastas") or naming a theme ("Navidad") are
     * split recipe by recipe; and the app's that gave part of what they held to a newer one
     * ("Postres" to "Repostería" and "Helados y sorbetes") offer to move those recipes.
     * Adds the ids it handles to [handled].
     */
    private fun proposeCategories(items: List<ContentItem>, language: String, recipes: List<RecipeBrief>, handled: MutableSet<Long>): List<CleanupProposal> {
        val proposals = mutableListOf<CleanupProposal>()
        val byCategory = recipes.groupBy { it.categoryId }

        items.filter { !it.isDefault }.groupBy { RecipeCategories.builtInFor(it.name) }.forEach { (builtIn, mine) ->
            if (builtIn == null) return@forEach
            val name = builtIn.name(language)
            val existing = items.firstOrNull { it.isDefault && RecipeCategories.named(it.name) == builtIn }
            val target = existing ?: mine.maxWith(compareBy<ContentItem> { it.usage }.thenBy { it.name })
            val sources = mine.filter { it.id != target.id }
            proposals += if (sources.isEmpty()) {
                CleanupProposal(ContentKind.CATEGORY, CleanupAction.RENAME, listOf(target), newName = name)
            } else {
                CleanupProposal(ContentKind.CATEGORY, CleanupAction.MERGE, listOf(target) + sources, target = target, newName = name)
            }
            handled += mine.map { it.id }
        }

        items.filter { it.id !in handled && it.usage > 0 }.forEach { item ->
            val inside = byCategory[item.id].orEmpty().sortedBy { it.name.lowercase() }
            if (inside.isEmpty()) return@forEach
            val builtIn = if (item.isDefault) RecipeCategories.named(item.name) else null
            val assignments = if (item.isDefault) {
                val targets = builtIn?.let { RecipeCategories.redistributionOf(it) }.orEmpty()
                if (targets.isEmpty()) return@forEach
                inside.mapNotNull { recipe ->
                    RecipeCategories.classify(recipe.name, targets)?.let { CategoryAssignment(recipe.id, recipe.name, it.name(language)) }
                }
            } else {
                val split = RecipeCategories.splitFor(item.name, language) ?: return@forEach
                inside.map { recipe ->
                    CategoryAssignment(recipe.id, recipe.name, RecipeCategories.fileRecipe(split, recipe.name, recipe.ingredients)?.name(language))
                }
            }
            if (assignments.none { it.target != null } && item.isDefault) return@forEach
            val tag = if (item.isDefault) null else RecipeCategories.splitFor(item.name, language)?.tag?.let { normalizedName(ContentKind.TAG, it, language) }
            // With no recipe filed by the rules, applying would change nothing: left unticked
            // until the user (or the assistant) gives some recipe a category.
            proposals += CleanupProposal(
                ContentKind.CATEGORY, CleanupAction.SPLIT, listOf(item),
                assignments = assignments, tag = tag, recommended = assignments.any { it.target != null }
            )
            handled += item.id
        }
        return proposals
    }

    /**
     * The existing entry [typed] most likely means when it is not written exactly like it: the same
     * name in another case, with or without accents, in singular or plural, an equipment variant or
     * a small typo ("Postrs"). Null when [typed] already exists as written or nothing is close.
     */
    fun similarExisting(kind: ContentKind, typed: String, existing: List<String>, language: String): String? {
        val clean = typed.trim()
        if (clean.isEmpty() || existing.any { it == clean }) return null
        val key = comparisonKey(kind, clean, language)
        if (key.isEmpty()) return null
        existing.firstOrNull { sameName(key, comparisonKey(kind, it, language)) }?.let { return it }
        // Typos: one wrong letter in short names, two in long ones.
        val allowed = when {
            key.length < 4 -> return null
            key.length < 8 -> 1
            else -> 2
        }
        return existing
            .map { it to editDistance(key, comparisonKey(kind, it, language)) }
            .filter { (_, distance) -> distance in 1..allowed }
            .minByOrNull { (_, distance) -> distance }
            ?.first
    }

    internal fun editDistance(a: String, b: String): Int {
        if (kotlin.math.abs(a.length - b.length) > 2) return Int.MAX_VALUE
        var previous = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val current = IntArray(b.length + 1)
            current[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
            }
            previous = current
        }
        return previous[b.length]
    }

    /** Groups of two or more entries that are the same thing written differently. */
    internal fun duplicateGroups(kind: ContentKind, items: List<ContentItem>, language: String): List<List<ContentItem>> {
        val parent = IntArray(items.size) { it }
        fun find(i: Int): Int {
            var x = i
            while (parent[x] != x) x = parent[x]
            return x
        }
        val keys = items.map { comparisonKey(kind, it.name, language) }
        for (i in items.indices) for (j in i + 1 until items.size) {
            if (sameName(keys[i], keys[j])) parent[find(j)] = find(i)
        }
        return items.indices.groupBy { find(it) }.values.filter { it.size > 1 }.map { group -> group.map { items[it] } }
    }

    /** Lower case, without accents, punctuation or extra spaces; equipment by its default name. */
    internal fun comparisonKey(kind: ContentKind, name: String, language: String): String {
        val base = if (kind == ContentKind.EQUIPMENT) KitchenEquipment.canonical(name, language) else name
        return base.trim().lowercase().decomposed()
            .replace(Regex("""\p{Mn}+"""), "")
            .symbolsToSpaces()
            .trim()
    }

    /** Same words, allowing singular and plural ("postre"/"postres", "flor"/"flores", "arroz"/"arroces"). */
    internal fun sameName(a: String, b: String): Boolean {
        if (a == b) return a.isNotEmpty()
        val wordsA = a.split(' ')
        val wordsB = b.split(' ')
        return wordsA.size == wordsB.size && wordsA.zip(wordsB).all { (x, y) -> sameWord(x, y) }
    }

    private fun sameWord(x: String, y: String): Boolean {
        if (x == y) return true
        val (short, long) = if (x.length <= y.length) x to y else y to x
        if (short.length < 3) return false
        return long == short + "s" || long == short + "es" ||
            (short.endsWith("z") && long == short.dropLast(1) + "ces") ||
            (short.endsWith("y") && long == short.dropLast(1) + "ies")
    }

    /**
     * How an entry of [kind] is written in Miga, the same whatever form is used most:
     * - categories in plural with a capital letter ("postre" -> "Postres");
     * - ingredients and products in singular with a capital letter, as the app's catalogue
     *   ("almendras crudas" -> "Almendra cruda");
     * - equipment by its default name, with a capital letter;
     * - tags in singular and lower case, as in the recipe packs ("Aperitivos" -> "aperitivo");
     * acronyms and brands are kept, and a few plural-only words too ("bebés"); see ContentNames.
     */
    fun normalizedName(kind: ContentKind, name: String, language: String): String {
        val clean = name.trim().replace(Regex("""\s+"""), " ")
        if (clean.isEmpty()) return clean
        return when (kind) {
            ContentKind.CATEGORY -> capitalized(if (' ' in clean) clean else plural(clean, language))
            ContentKind.EQUIPMENT -> capitalized(KitchenEquipment.canonical(clean, language))
            ContentKind.INGREDIENT -> capitalized(ContentNames.singular(lowerInitial(clean), language))
            ContentKind.INGREDIENT_CATEGORY -> capitalized(clean)
            ContentKind.TAG -> ContentNames.singular(
                clean.split(' ').joinToString(" ") { if (ContentNames.isAcronymOrBrand(it)) it else it.lowercase() },
                language
            )
        }
    }

    /** "Almendras" -> "almendras" so its words read as plain words (an acronym stays). */
    private fun lowerInitial(text: String): String =
        if (text.isNotEmpty() && !ContentNames.isAcronymOrBrand(text.substringBefore(' '))) text.replaceFirstChar { it.lowercase() } else text

    private fun capitalized(text: String): String = text.replaceFirstChar { it.uppercase() }

    /**
     * Plural of a single word: Spanish "postre" -> "postres", "arroz" -> "arroces", "jamón" ->
     * "jamones"; English "dessert" -> "desserts", "dish" -> "dishes", "pastry" -> "pastries".
     * Words already in plural, with digits or in capitals (brands, acronyms) are kept.
     */
    internal fun plural(word: String, language: String): String {
        val lower = word.lowercase()
        if (lower.endsWith("s") || word.any { it.isDigit() } || (word.length > 1 && word == word.uppercase())) return word
        return if (language == "es") {
            when {
                lower.last() in "aeiouáéó" -> word + "s"
                lower.endsWith("z") -> word.dropLast(1) + "ces"
                lower.last() in "íú" -> word + "es"
                else -> {
                    // "jamón" -> "jamones": the stress moves, so the accent goes.
                    val accented = mapOf('á' to 'a', 'é' to 'e', 'í' to 'i', 'ó' to 'o', 'ú' to 'u')
                    val index = word.length - 2
                    val stem = if (index >= 0 && word[index].lowercaseChar() in accented) {
                        word.substring(0, index) + accented.getValue(word[index].lowercaseChar()) + word.substring(index + 1)
                    } else {
                        word
                    }
                    stem + "es"
                }
            }
        } else {
            when {
                lower.endsWith("y") && lower.length > 1 && lower[lower.length - 2] !in "aeiou" -> word.dropLast(1) + "ies"
                lower.endsWith("x") || lower.endsWith("z") || lower.endsWith("ch") || lower.endsWith("sh") -> word + "es"
                else -> word + "s"
            }
        }
    }
}
