package org.calamares.miga.data.content

import org.calamares.miga.data.ai.KnownLabels
import org.calamares.miga.data.search.SocialPostRecipe
import org.calamares.miga.data.vision.categoryByDish

/** A recipe whose title reads like a social media caption, with the dish name to give it. */
data class TitleFix(
    val recipeId: Long,
    val oldName: String,
    val newName: String,
    val oldCategory: String?,
    /** The category for the new name when it differs from the current one; null keeps it. */
    val newCategory: String?
)

/**
 * Finds imported recipes titled with a post's caption ("Hoy te enseño otro clásico, ternera a la
 * jardinera, un guiso…") and proposes the dish's name ("Ternera a la jardinera") with the
 * category that name suggests, since the old one was guessed from the caption. Pure.
 */
object RecipeTitleCleanup {

    /** What [propose] needs of a recipe. */
    data class Brief(val id: Long, val name: String, val categoryName: String?, val ingredients: List<String>)

    fun propose(recipes: List<Brief>, categories: List<String>): List<TitleFix> {
        val known = KnownLabels(categories, emptyList())
        return recipes.mapNotNull { recipe ->
            val trimmed = recipe.name.trim()
            val dish = SocialPostRecipe.dishTitle(trimmed).trim()
            if (dish.isEmpty() || dish == trimmed) return@mapNotNull null
            val guessed = categoryByDish(dish, recipe.ingredients, known)
            TitleFix(
                recipeId = recipe.id,
                oldName = recipe.name,
                newName = dish,
                oldCategory = recipe.categoryName,
                newCategory = guessed?.takeIf { it != recipe.categoryName }
            )
        }
    }
}
