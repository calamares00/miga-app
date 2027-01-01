package org.calamares.miga.data.export

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.reinterpret
import org.calamares.miga.L10n
import org.calamares.miga.PluralId
import org.calamares.miga.R
import org.calamares.miga.TextId
import org.calamares.miga.TextSource
import org.calamares.miga.data.io.toNSData
import org.calamares.miga.data.local.AppFiles
import org.calamares.miga.data.local.openPhoto
import org.calamares.miga.data.local.photoOf
import org.calamares.miga.data.model.Difficulty
import org.calamares.miga.data.model.Ingredient
import org.calamares.miga.data.model.IngredientGroup
import org.calamares.miga.data.model.Recipe
import org.calamares.miga.data.model.RecipePhoto
import org.calamares.miga.data.model.StepGroup
import platform.CoreFoundation.CFRelease
import platform.CoreGraphics.CGContextDrawPDFPage
import platform.CoreGraphics.CGContextScaleCTM
import platform.CoreGraphics.CGContextTranslateCTM
import platform.CoreGraphics.CGPDFDocumentCreateWithURL
import platform.CoreGraphics.CGPDFDocumentGetNumberOfPages
import platform.CoreGraphics.CGPDFDocumentGetPage
import platform.CoreGraphics.CGPDFDocumentRelease
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.Foundation.writeToFile
import platform.UIKit.UIGraphicsBeginImageContextWithOptions
import platform.UIKit.UIGraphicsEndImageContext
import platform.UIKit.UIGraphicsGetCurrentContext
import platform.UIKit.UIGraphicsGetImageFromCurrentImageContext
import platform.UIKit.UIImagePNGRepresentation

/**
 * The PDF and the picture of a recipe, drawn by the iPhone. What they look like is kept in
 * [PROOF] for a person to look at (see .github/workflows/ios-proof.yml).
 */
@OptIn(ExperimentalForeignApi::class)
class IosRecipePrinterTest {
    private val photo = AppFiles.uri("photos", "printer-test.jpg")
    private val secondPhoto = AppFiles.uri("photos", "printer-test-2.jpg")
    private val written = mutableListOf(photo, secondPhoto)

    @BeforeTest
    fun textsAndPhoto() {
        L10n.source = object : TextSource {
            override val language = "es"
            override fun text(id: TextId, args: Array<out Any?>) = when (id) {
                R.string.ingredients -> "Ingredientes"
                R.string.method -> "Preparación"
                R.string.notes -> "Notas"
                R.string.contents -> "Índice"
                R.string.servings_x -> " · ${args[0]} raciones"
                R.string.miga_page_x_x -> "Miga · Página ${args[0]} de ${args[1]}"
                R.string.recipe_count_many -> "${args[0]} recetas"
                R.string.image_card_signature -> "Hecho con Miga"
                else -> "Texto"
            }
            override fun plural(id: PluralId, count: Int, args: Array<out Any?>) = "$count"
        }
        val width = 800
        val pixels = IntArray(width * 600) { 0xFF000000.toInt() or ((it % width) * 255 / width shl 16) or ((it / width) * 255 / 600 shl 8) or 0x60 }
        assertTrue(AppFiles.write(photo, photoOf(pixels, width, 600).jpeg(90)))
        assertTrue(AppFiles.write(secondPhoto, photoOf(pixels, width, 600).turned(90).jpeg(90)))
        NSFileManager.defaultManager.createDirectoryAtPath(PROOF, withIntermediateDirectories = true, attributes = null, error = null)
    }

    @AfterTest
    fun reset() {
        L10n.source = null
        written.forEach { AppFiles.delete(it) }
    }

    @Test
    fun `a short recipe fits on one page`() {
        val file = file("recipe.pdf")
        val pages = mutableListOf<Pair<Int, Int>>()
        IosRecipePrinter.recipePdf(file, recipe("Tortilla de patatas", withPhoto = false), onPage = { page, total -> pages += page to total })
        assertEquals(listOf(1 to 1), pages)
        assertEquals(1, pagesOf(file, keepAs = "recipe"))
    }

    @Test
    fun `a long recipe goes on to the next page`() {
        val file = file("long.pdf")
        IosRecipePrinter.recipePdf(file, recipe("Cocido", steps = 60), onPage = { _, _ -> })
        assertTrue(pagesOf(file, keepAs = "long") > 1)
        // Its two photos go in as JPEGs of the size they are drawn at, not pixel by pixel.
        assertTrue(AppFiles.size(file) in 5_000..400_000, "The PDF weighs ${AppFiles.size(file)} bytes")
    }

    @Test
    fun `a book has a cover and a table of contents and starts each recipe on a page`() {
        val file = file("book.pdf")
        val recipes = listOf(recipe("Gazpacho", "Sopas y cremas", withPhoto = false), recipe("Flan", "Postres", withPhoto = false), recipe("Croquetas", null, withPhoto = false))
        var total = 0
        IosRecipePrinter.bookPdf(file, "Recetas de casa", null, recipes, onPage = { _, pages -> total = pages })
        assertEquals(5, total)
        assertEquals(5, pagesOf(file, keepAs = "book", upTo = 3))
    }

    @Test
    fun `an export that is cancelled stops and says so`() {
        val file = file("cancelled.pdf")
        assertFailsWith<IllegalStateException> {
            IosRecipePrinter.recipePdf(file, recipe("Cocido", steps = 60), onPage = { page, _ -> check(page < 2) { "Cancelled" } })
        }
    }

    @Test
    fun `the picture has the width of a phone and everything in the recipe`() {
        listOf(true, false).forEach { withPhoto ->
            val file = file("picture-$withPhoto.jpg")
            IosRecipePrinter.recipeImage(file, recipe("Tortilla de patatas", withPhoto = withPhoto), accent = 0xFF2D8257.toInt())
            val bytes = assertNotNull(AppFiles.read(file))
            val picture = assertNotNull(openPhoto(bytes, 20_000))
            assertEquals(1080, picture.width)
            assertTrue(picture.height > 1500, "Only ${picture.height} high")
            bytes.toNSData().writeToFile("$PROOF/picture-${if (withPhoto) "with" else "without"}-photo.jpg", atomically = true)
        }
    }

    private fun file(name: String) = AppFiles.cached("printer-test", name).also { written += it }

    /** How many pages the PDF has; the first [upTo] are kept as pictures named [keepAs]. */
    private fun pagesOf(file: String, keepAs: String, upTo: Int = 2): Int {
        val url = CFBridgingRetain(NSURL.fileURLWithPath(assertNotNull(AppFiles.path(file))))
        val document = assertNotNull(CGPDFDocumentCreateWithURL(url?.reinterpret()), "Not a PDF")
        CFRelease(url)
        val pages = CGPDFDocumentGetNumberOfPages(document).toInt()
        for (number in 1..minOf(pages, upTo)) {
            UIGraphicsBeginImageContextWithOptions(CGSizeMake(595.0 * 2, 842.0 * 2), true, 1.0)
            fill(0xFFFFFFFF.toInt(), 0.0, 0.0, 595.0 * 2, 842.0 * 2)
            val context = UIGraphicsGetCurrentContext()
            CGContextTranslateCTM(context, 0.0, 842.0 * 2)
            CGContextScaleCTM(context, 2.0, -2.0)
            CGContextDrawPDFPage(context, CGPDFDocumentGetPage(document, number.toULong()))
            UIGraphicsGetImageFromCurrentImageContext()?.let { UIImagePNGRepresentation(it) }?.writeToFile("$PROOF/$keepAs-page-$number.png", atomically = true)
            UIGraphicsEndImageContext()
        }
        CGPDFDocumentRelease(document)
        return pages
    }

    private fun recipe(name: String, category: String? = "Huevos", steps: Int = 3, withPhoto: Boolean = true) = Recipe(
        uid = "uid-$name",
        recipeBookId = 1L,
        recipeBookName = "Recetas de casa",
        name = name,
        categoryId = null,
        categoryName = category,
        difficulty = Difficulty.EASY,
        prepTimeMinutes = 15,
        cookTimeMinutes = 30,
        servings = 4,
        notes = "Mejor **de un día para otro**.\n- Con cebolla\n- Sin cebolla",
        source = "",
        isFavorite = false,
        timesCooked = 0,
        createdAt = 0L,
        updatedAt = 0L,
        photos = if (withPhoto) listOf(RecipePhoto(photo, isCover = true), RecipePhoto(secondPhoto, isCover = false)) else emptyList(),
        ingredientGroups = listOf(
            IngredientGroup(null, listOf(Ingredient("patatas", 1.0, "kg"), Ingredient("huevos", 6.0, null), Ingredient("aceite de oliva virgen extra", 250.0, "ml"))),
            IngredientGroup("Para acompañar", listOf(Ingredient("pan", null, null, optional = true)))
        ),
        stepGroups = listOf(
            StepGroup(null, List(steps) { "Pela y corta las patatas en láminas finas, *sin lavarlas después*, y fríelas a fuego suave hasta que estén tiernas (paso ${it + 1})." })
        ),
        tags = listOf("clásicos"),
        utensils = listOf("Sartén"),
        rating = 5,
        originCountry = "ES"
    )

    private companion object {
        /** On the Mac that runs the simulator, which shares its disk with it. */
        const val PROOF = "/tmp/miga-ios-proof"
    }
}
