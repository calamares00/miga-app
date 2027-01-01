package org.calamares.miga.data.export

import org.calamares.miga.data.model.Recipe
import org.calamares.miga.data.model.RecipeBook

/** Draws recipes on paper and as pictures, with what each system has for it. The files are addresses of AppFiles. */
interface RecipePrinter {
    /** [onPage] comes before each page; throwing from it stops the document. */
    fun recipePdf(file: String, recipe: Recipe, onPage: (page: Int, total: Int) -> Unit)

    /** Several recipes titled [title], with the cover of [book] when they are one. */
    fun bookPdf(file: String, title: String, book: RecipeBook?, recipes: List<Recipe>, onPage: (page: Int, total: Int) -> Unit)

    /** A picture for social networks, a JPEG; [accent] is the colour of the theme. */
    fun recipeImage(file: String, recipe: Recipe, accent: Int)
}
