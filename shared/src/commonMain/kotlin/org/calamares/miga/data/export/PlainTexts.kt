package org.calamares.miga.data.export

import org.calamares.miga.data.share.ShareSignature
import org.calamares.miga.data.model.formatDuration
import org.calamares.miga.data.model.SourceText
import org.calamares.miga.data.model.displayText
import org.calamares.miga.data.model.RichText
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.data.model.Recipe
import org.calamares.miga.data.model.RecipeOrigin
import org.calamares.miga.data.model.ShoppingListGroup
import org.calamares.miga.data.model.displayCategoryName
import org.calamares.miga.data.model.formatQuantity

/** The shopping list as plain text, to send it to someone without Miga. */
fun shoppingListText(groups: List<ShoppingListGroup>): String = buildString {
    appendLine(L10n.str(R.string.shopping_list))
    groups.forEach { group ->
        appendLine()
        appendLine(displayCategoryName(group.categoryName).uppercase())
        group.items.forEach { item ->
            append(if (item.checked) "[x] " else "[ ] ")
            appendLine(listOfNotNull(item.quantity?.let { formatQuantity(it) }, item.unit, item.name).joinToString(" "))
        }
    }
    appendLine()
    append(ShareSignature.text("list"))
}

/** A recipe as plain text, to send it to someone without Miga. */
fun recipeText(recipe: Recipe): String = buildString {
    appendLine(recipe.name)
    appendLine("—".repeat(recipe.name.length.coerceAtMost(40)))
    append(recipe.difficulty.label)
    recipe.categoryName?.let { append(" · ").append(it) }
    RecipeOrigin.label(recipe.origin, recipe.originCountry)?.let { append(" · ").append(it) }
    recipe.totalTimeMinutes?.let { append(" · ").append(formatDuration(it)) }
    appendLine(L10n.str(R.string.servings_x, recipe.servings))
    if (recipe.utensils.isNotEmpty()) appendLine(L10n.str(R.string.utensils) + ": " + recipe.utensils.joinToString(", "))
    appendLine()
    appendLine(L10n.str(R.string.ingredients).uppercase())
    recipe.ingredientGroups.forEach { group ->
        if (group.ingredients.isNotEmpty()) {
            group.name?.let { appendLine(it.uppercase()) }
            group.ingredients.forEach { appendLine("- " + it.displayText()) }
        }
    }
    appendLine()
    appendLine(L10n.str(R.string.method).uppercase())
    recipe.stepGroups.forEach { group ->
        if (group.instructions.isNotEmpty()) {
            group.name?.let { appendLine(it.uppercase()) }
            group.instructions.forEachIndexed { index, instruction -> appendLine("${index + 1}. ${RichText.toPlainText(instruction)}") }
        }
    }
    if (recipe.notes.isNotBlank()) {
        appendLine()
        appendLine(L10n.str(R.string.notes).uppercase())
        appendLine(RichText.toPlainText(recipe.notes))
    }
    if (recipe.source.isNotBlank()) {
        appendLine()
        appendLine(L10n.str(R.string.source) + ": " + SourceText.plain(recipe.source))
    }
    appendLine()
    append(ShareSignature.text("recipe"))
}
