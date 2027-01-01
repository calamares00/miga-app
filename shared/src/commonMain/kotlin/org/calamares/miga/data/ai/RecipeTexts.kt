package org.calamares.miga.data.ai

import org.calamares.miga.data.model.Recipe
import org.calamares.miga.data.model.displayText

/**
 * A recipe's ingredients as the health and nutrition prompts read them: one "- 200 g de harina"
 * line each, under its sub-recipe's name when it has one. miga-server builds the same text (see
 * ServerMirrorGoldenTest).
 */
fun recipeIngredientsText(recipe: Recipe): String = recipe.ingredientGroups.joinToString("\n") { group ->
    group.name?.let { "$it:\n" }.orEmpty() + group.ingredients.joinToString("\n") { "- ${it.displayText()}" }
}

/** A recipe's steps for the same prompts, one "- " line each. */
fun recipeStepsText(recipe: Recipe): String = recipe.stepGroups.joinToString("\n") { group ->
    group.name?.let { "$it:\n" }.orEmpty() + group.instructions.joinToString("\n") { "- $it" }
}
