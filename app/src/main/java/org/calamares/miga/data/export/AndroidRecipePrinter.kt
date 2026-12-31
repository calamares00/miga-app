package org.calamares.miga.data.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfDocument
import java.io.OutputStream
import okio.buffer
import org.calamares.miga.data.io.IOException
import org.calamares.miga.data.local.AppFiles
import org.calamares.miga.data.model.Recipe
import org.calamares.miga.data.model.RecipeBook

/** With Android's canvas: see [PdfRecipeRenderer] and [RecipeImageCard]. */
class AndroidRecipePrinter(private val context: Context) : RecipePrinter {

    override fun recipePdf(file: String, recipe: Recipe, onPage: (page: Int, total: Int) -> Unit) =
        write(PdfRecipeRenderer.render(recipe, onPage), file)

    override fun bookPdf(file: String, title: String, book: RecipeBook?, recipes: List<Recipe>, onPage: (page: Int, total: Int) -> Unit) =
        write(PdfRecipeRenderer.renderBook(title, book?.coverPhotoUri, recipes, book?.author.orEmpty(), book?.description.orEmpty(), onPage), file)

    override fun recipeImage(file: String, recipe: Recipe, accent: Int) {
        val bitmap = RecipeImageCard.render(context, recipe, accent)
        try {
            open(file).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        } finally {
            bitmap.recycle()
        }
    }

    private fun write(document: PdfDocument, file: String) = try {
        open(file).use { document.writeTo(it) }
    } finally {
        document.close()
    }

    private fun open(file: String): OutputStream = (AppFiles.sink(file) ?: throw IOException("No file")).buffer().outputStream()
}
