package org.calamares.miga.data.export

import kotlinx.cinterop.ExperimentalForeignApi
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.data.io.IOException
import org.calamares.miga.data.local.AppFiles
import org.calamares.miga.data.model.Recipe
import org.calamares.miga.data.model.RecipeBook
import org.calamares.miga.data.model.RecipeOrigin
import org.calamares.miga.data.model.SourceText
import org.calamares.miga.data.model.UNCATEGORIZED_CATEGORY_LABEL
import org.calamares.miga.data.model.displayText
import org.calamares.miga.data.model.formatDuration
import platform.CoreGraphics.CGContextClipToRect
import platform.CoreGraphics.CGContextRestoreGState
import platform.CoreGraphics.CGContextSaveGState
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSAttributedString
import platform.Foundation.NSFileManager
import platform.Foundation.writeToFile
import platform.UIKit.UIGraphicsBeginPDFContextToFile
import platform.UIKit.UIGraphicsBeginPDFPageWithInfo
import platform.UIKit.UIGraphicsEndPDFContext
import platform.UIKit.UIGraphicsGetCurrentContext
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import kotlin.math.max
import kotlin.math.min

// Same layout as the Android app's PdfRecipeRenderer and the PDF generator of miga-server: keep
// sizes, margins and section order in step so a PDF looks the same wherever it is made.
private const val PAGE_WIDTH = 595.0
private const val PAGE_HEIGHT = 842.0
private const val MARGIN = 40.0
private const val CONTENT_TOP = MARGIN + 20.0
private const val CONTENT_BOTTOM = PAGE_HEIGHT - MARGIN - 20.0
private const val CONTENT_WIDTH = PAGE_WIDTH - 2 * MARGIN

private const val MAX_HERO_IMAGE_HEIGHT = 260.0
private const val THUMB_SIZE = 110.0
private const val THUMBS_PER_ROW = 4
private const val THUMB_GAP = 10.0
private const val COVER_IMAGE_BOX = 300.0

/** Resolution of the photos in the PDF: sharp on a phone or printed, without bloating the file. */
private const val IMAGE_PIXELS_PER_POINT = 1.5

private const val ACCENT_COLOR = 0xFFC1633D.toInt()
private const val MUTED_COLOR = 0xFF6B6055.toInt()
private const val RULE_COLOR = 0xFFE0D8CE.toInt()

private object Styles {
    val coverTitle = TextStyle(30.0, bold = true, align = Align.CENTRE, lineGap = 0.0)
    val coverSubtitle = TextStyle(14.0, MUTED_COLOR, align = Align.CENTRE)
    val coverAuthor = TextStyle(16.0, align = Align.CENTRE)
    val coverAbout = TextStyle(15.0, MUTED_COLOR, italicSerif = true, align = Align.CENTRE, lineGap = 0.0)
    val tocTitle = TextStyle(20.0, bold = true)
    val tocCategory = TextStyle(13.0, ACCENT_COLOR, bold = true)
    val tocEntry = TextStyle(12.5)
    val tocPageNum = TextStyle(12.5, MUTED_COLOR, align = Align.END)
    val title = TextStyle(22.0, bold = true)
    val meta = TextStyle(12.0, MUTED_COLOR)
    val header = TextStyle(16.0, bold = true)
    val subHeader = TextStyle(14.0, ACCENT_COLOR, bold = true)
    val body = TextStyle(13.0)
    val runningHeader = TextStyle(10.0, MUTED_COLOR)
    val footer = TextStyle(9.5, MUTED_COLOR, align = Align.CENTRE)
}

/**
 * A unit of content to lay out. Every item knows its height before it is drawn, so the page of
 * every item is known (see [IosRecipePrinter.layoutItems]) before anything is drawn. Images only
 * keep their address and shape: they are opened right before they are drawn, so a large book does
 * not hold every photo in memory at once.
 */
private sealed interface Item {
    val spacingBefore: Double
    val height: Double

    class Text(text: NSAttributedString, style: TextStyle, override val spacingBefore: Double, val forceNewPage: Boolean = false) : Item {
        val box = TextBox(text, CONTENT_WIDTH, style)
        override val height: Double get() = box.height
    }

    class Image(val uri: String, val width: Double, override val height: Double, override val spacingBefore: Double) : Item

    class ThumbRow(val uris: List<String>, override val spacingBefore: Double) : Item {
        override val height: Double get() = THUMB_SIZE
    }

    class TocCategory(val name: String, override val spacingBefore: Double) : Item {
        override val height: Double get() = Styles.tocCategory.size * 1.4
    }

    class TocRecipe(val name: String, val page: Int, override val spacingBefore: Double) : Item {
        override val height: Double get() = Styles.tocEntry.size * 1.4
    }
}

private class PlacedItem(val item: Item, val page: Int, val y: Double)

/** Draws recipes with what an iPhone has for it: a recipe or a whole book as an A4 PDF, and the picture of [RecipeImageCard]. */
@OptIn(ExperimentalForeignApi::class)
object IosRecipePrinter : RecipePrinter {

    override fun recipePdf(file: String, recipe: Recipe, onPage: (page: Int, total: Int) -> Unit) {
        val placed = layoutItems(recipeItems(recipe, forceNewPageForTitle = false), startPage = 1)
        val totalPages = placed.maxOfOrNull { it.page } ?: 1
        val byPage = placed.groupBy { it.page }
        document(file) {
            for (pageNum in 1..totalPages) {
                onPage(pageNum, totalPages)
                page()
                drawHeaderFooter(recipe.name, pageNum, totalPages)
                byPage[pageNum]?.forEach { drawItem(it.item, it.y) }
            }
        }
    }

    /**
     * A cover, a table of contents grouped by category with the real page of every recipe, and the
     * recipes in the same order.
     *
     * The table of contents needs the page where each recipe starts, which is only known after
     * laying out everything before it. So it is laid out twice: first with dummy numbers to learn
     * how many pages it takes (its height does not depend on the numbers), and again with the real
     * ones once the recipes after it have their pages.
     */
    override fun bookPdf(file: String, title: String, book: RecipeBook?, recipes: List<Recipe>, onPage: (page: Int, total: Int) -> Unit) {
        val ordered = groupedByCategory(recipes)
        val tocPageCount = layoutItems(tocItems(ordered) { 0 }, startPage = 1).maxOfOrNull { it.page } ?: 1
        val contentStartPage = 2 + tocPageCount

        val recipeItemLists = ordered.map { recipe -> recipe to recipeItems(recipe, forceNewPageForTitle = true) }
        val contentPlaced = layoutItems(recipeItemLists.flatMap { it.second }, startPage = contentStartPage)
        val startPageByRecipe = mutableMapOf<String, Int>()
        var cursor = 0
        recipeItemLists.forEach { (recipe, items) ->
            startPageByRecipe[recipe.uid] = contentPlaced.getOrNull(cursor)?.page ?: contentStartPage
            cursor += items.size
        }
        val totalPages = contentPlaced.maxOfOrNull { it.page } ?: (contentStartPage - 1)
        val tocByPage = layoutItems(tocItems(ordered) { startPageByRecipe.getValue(it.uid) }, startPage = 1).groupBy { it.page }
        val contentByPage = contentPlaced.groupBy { it.page }

        document(file) {
            onPage(1, totalPages)
            page()
            drawCoverPage(title, book?.coverPhotoUri, ordered.size, book?.author.orEmpty(), book?.description.orEmpty())
            for (localPage in 1..tocPageCount) {
                onPage(1 + localPage, totalPages)
                page()
                drawHeaderFooter(null, 1 + localPage, totalPages)
                tocByPage[localPage]?.forEach { drawItem(it.item, it.y) }
            }
            for (pageNum in contentStartPage..totalPages) {
                onPage(pageNum, totalPages)
                page()
                drawHeaderFooter(title, pageNum, totalPages)
                contentByPage[pageNum]?.forEach { drawItem(it.item, it.y) }
            }
        }
    }

    override fun recipeImage(file: String, recipe: Recipe, accent: Int) {
        val path = pathOf(file)
        if (!RecipeImageCard.render(recipe, accent).writeToFile(path, atomically = true)) throw IOException("The picture was not written")
    }

    private fun pathOf(file: String): String {
        val path = AppFiles.path(file) ?: throw IOException("No file")
        NSFileManager.defaultManager.createDirectoryAtPath(path.substringBeforeLast('/'), withIntermediateDirectories = true, attributes = null, error = null)
        return path
    }

    /** What is drawn in [pages] goes to the PDF at [file]; an exception (a cancelled export) closes it and goes on up. */
    private fun document(file: String, pages: () -> Unit) {
        if (!UIGraphicsBeginPDFContextToFile(pathOf(file), CGRectMake(0.0, 0.0, PAGE_WIDTH, PAGE_HEIGHT), null)) throw IOException("The PDF was not started")
        try {
            pages()
        } finally {
            UIGraphicsEndPDFContext()
        }
    }

    private fun page() = UIGraphicsBeginPDFPageWithInfo(CGRectMake(0.0, 0.0, PAGE_WIDTH, PAGE_HEIGHT), null)

    /** Recipes sorted by category (alphabetically, uncategorized last) and then by name. */
    private fun groupedByCategory(recipes: List<Recipe>): List<Recipe> {
        val uncategorized = UNCATEGORIZED_CATEGORY_LABEL
        return recipes.groupBy { it.categoryName?.takeIf { name -> name.isNotBlank() } ?: uncategorized }
            .entries.sortedBy { (category, _) -> if (category == uncategorized) "\uFFFF" else category.lowercase() }
            .flatMap { (_, group) -> group.sortedBy { it.name.lowercase() } }
    }

    private fun text(text: String, style: TextStyle, spacingBefore: Double, forceNewPage: Boolean = false) =
        Item.Text(styled(text, style), style, spacingBefore, forceNewPage)

    private fun tocItems(ordered: List<Recipe>, pageNumberFor: (Recipe) -> Int): List<Item> {
        val items = mutableListOf<Item>()
        items += text(L10n.str(R.string.contents), Styles.tocTitle, 0.0)
        var lastCategory: String? = null
        ordered.forEach { recipe ->
            val category = recipe.categoryName?.takeIf { it.isNotBlank() } ?: UNCATEGORIZED_CATEGORY_LABEL
            if (category != lastCategory) {
                items += Item.TocCategory(category, if (lastCategory == null) 20.0 else 16.0)
                lastCategory = category
            }
            items += Item.TocRecipe(recipe.name, pageNumberFor(recipe), 8.0)
        }
        return items
    }

    private fun recipeItems(recipe: Recipe, forceNewPageForTitle: Boolean): List<Item> {
        val items = mutableListOf<Item>()
        items += text(recipe.name, Styles.title, if (forceNewPageForTitle) 16.0 else 0.0, forceNewPage = forceNewPageForTitle)

        val meta = buildString {
            append(recipe.difficulty.label)
            recipe.categoryName?.let { append(" · ").append(it) }
            // Without the flag, as in the other PDFs.
            (recipe.origin?.takeIf { it.isNotBlank() } ?: recipe.originCountry?.let { RecipeOrigin.countryName(it) })?.let { append(" · ").append(it) }
            recipe.totalTimeMinutes?.let { append(" · ").append(formatDuration(it)) }
            append(L10n.str(R.string.servings_x, recipe.servings))
        }
        items += text(meta, Styles.meta, 6.0)

        val shapes = mutableMapOf<String, Pair<Double, Double>?>()
        fun shape(uri: String) = shapes.getOrPut(uri) { photo(uri, 64)?.pixels() }
        val coverUri = recipe.coverPhotoUri
        if (coverUri != null) {
            shape(coverUri)?.let { (width, height) ->
                val (drawWidth, drawHeight) = imageDrawSize(width, height)
                items += Item.Image(coverUri, drawWidth, drawHeight, 12.0)
            }
        }
        val extraUris = recipe.photos.map { it.uri }.filter { it != coverUri && shape(it) != null }
        extraUris.chunked(THUMBS_PER_ROW).forEachIndexed { index, row ->
            items += Item.ThumbRow(row, if (index == 0) 10.0 else THUMB_GAP)
        }

        if (recipe.utensils.isNotEmpty()) {
            items += text(L10n.str(R.string.utensils) + ": " + recipe.utensils.joinToString(", "), Styles.body, 10.0)
        }
        if (recipe.tags.isNotEmpty()) {
            items += text(L10n.str(R.string.tags) + ": " + recipe.tags.joinToString(", "), Styles.body, 4.0)
        }

        items += text(L10n.str(R.string.ingredients), Styles.header, 18.0)
        recipe.ingredientGroups.forEach { group ->
            if (group.ingredients.isNotEmpty()) {
                group.name?.let { items += text(it, Styles.subHeader, 10.0) }
                group.ingredients.forEach { ingredient -> items += text("• " + ingredient.displayText(), Styles.body, 4.0) }
            }
        }

        fun richText(text: String, spacingBefore: Double, before: String = "") = Item.Text(rich(text, Styles.body, before), Styles.body, spacingBefore)

        items += text(L10n.str(R.string.method), Styles.header, 18.0)
        recipe.stepGroups.forEach { group ->
            if (group.instructions.isNotEmpty()) {
                group.name?.let { items += text(it, Styles.subHeader, 10.0) }
                group.instructions.forEachIndexed { index, instruction -> items += richText(instruction, 6.0, before = "${index + 1}. ") }
            }
        }

        if (recipe.notes.isNotBlank()) {
            items += text(L10n.str(R.string.notes), Styles.header, 18.0)
            items += richText(recipe.notes, 4.0)
        }
        if (recipe.tips.isNotEmpty()) {
            items += text(L10n.str(R.string.editor_recipe_tips), Styles.header, 18.0)
            recipe.tips.forEach { tip ->
                items += text(tip.title, Styles.subHeader, 8.0)
                if (tip.body.isNotBlank()) items += richText(tip.body, 2.0)
            }
        }
        if (recipe.faq.isNotEmpty()) {
            items += text(L10n.str(R.string.recipe_faq_title), Styles.header, 18.0)
            recipe.faq.forEach { item ->
                items += text(item.question, Styles.subHeader, 8.0)
                items += richText(item.answer, 2.0)
            }
        }
        if (recipe.source.isNotBlank()) {
            items += text(L10n.str(R.string.source) + ": " + SourceText.plain(recipe.source), Styles.body, 10.0)
        }
        return items
    }

    /** Gives every item its page and its place on it, before anything is drawn. */
    private fun layoutItems(items: List<Item>, startPage: Int): List<PlacedItem> {
        val placed = mutableListOf<PlacedItem>()
        var page = startPage
        var y = CONTENT_TOP
        items.forEach { item ->
            val needed = item.spacingBefore + item.height
            val mustBreak = y > CONTENT_TOP && ((item is Item.Text && item.forceNewPage) || y + needed > CONTENT_BOTTOM)
            if (mustBreak) {
                page++
                y = CONTENT_TOP
            }
            y += item.spacingBefore
            placed += PlacedItem(item, page, y)
            y += item.height
        }
        return placed
    }

    /** Size of a full-width image, capped at [MAX_HERO_IMAGE_HEIGHT] while keeping its shape. */
    private fun imageDrawSize(width: Double, height: Double): Pair<Double, Double> {
        val naturalHeight = CONTENT_WIDTH * height / width
        val drawHeight = min(naturalHeight, MAX_HERO_IMAGE_HEIGHT)
        val drawWidth = if (drawHeight < naturalHeight) drawHeight * width / height else CONTENT_WIDTH
        return drawWidth to drawHeight
    }

    private fun drawItem(item: Item, y: Double) {
        when (item) {
            is Item.Text -> item.box.draw(MARGIN, y)
            is Item.Image -> photoForBox(item.uri, item.width, item.height)?.drawInRect(CGRectMake(MARGIN + (CONTENT_WIDTH - item.width) / 2, y, item.width, item.height))
            is Item.ThumbRow -> item.uris.forEachIndexed { index, uri ->
                photoForBox(uri, THUMB_SIZE, THUMB_SIZE)?.let { drawCropped(it, MARGIN + index * (THUMB_SIZE + THUMB_GAP), y, THUMB_SIZE, THUMB_SIZE) }
            }
            is Item.TocCategory -> TextBox(styled(item.name.uppercase(), Styles.tocCategory), CONTENT_WIDTH, Styles.tocCategory, maxLines = 1).draw(MARGIN, y)
            is Item.TocRecipe -> drawTocRow(item.name, item.page, y)
        }
    }

    /** One line of the table of contents: the name, dots up to the page number and the number on the right. */
    private fun drawTocRow(name: String, pageNumber: Int, y: Double) {
        val number = TextBox(styled(pageNumber.toString(), Styles.tocPageNum), CONTENT_WIDTH, Styles.tocPageNum, maxLines = 1)
        val availableForName = CONTENT_WIDTH - number.textWidth - 16.0
        val entry = TextBox(styled(name, Styles.tocEntry), availableForName, Styles.tocEntry, maxLines = 1)
        entry.draw(MARGIN, y)
        val dotsStart = entry.textWidth + 4.0
        val dotsEnd = availableForName - 4.0
        val dotWidth = TextBox(styled(". ", Styles.tocEntry), CONTENT_WIDTH, Styles.tocEntry, maxLines = 1).textWidth
        val dots = ((dotsEnd - dotsStart) / dotWidth).toInt()
        if (dots > 0) TextBox(styled(". ".repeat(dots), Styles.tocEntry), CONTENT_WIDTH, Styles.tocEntry, maxLines = 1).draw(MARGIN + dotsStart, y)
        number.draw(MARGIN, y)
    }

    private fun drawCoverPage(bookName: String, coverPhotoUri: String?, recipeCount: Int, author: String, about: String) {
        var y = 140.0
        coverPhotoUri?.let { photo(it, (COVER_IMAGE_BOX * IMAGE_PIXELS_PER_POINT).toInt()) }?.let { cover ->
            val (width, height) = cover.pixels()
            val scale = min(COVER_IMAGE_BOX / width, COVER_IMAGE_BOX / height)
            compressed(cover).drawInRect(CGRectMake((PAGE_WIDTH - width * scale) / 2, y, width * scale, height * scale))
            y += height * scale + 30.0
        }
        fun centred(text: String, style: TextStyle, width: Double = CONTENT_WIDTH): Double {
            val box = TextBox(styled(text, style), width, style)
            box.draw((PAGE_WIDTH - width) / 2, y)
            return box.height
        }
        y += centred(bookName, Styles.coverTitle) + 12.0
        if (author.isNotBlank()) y += centred(author.trim(), Styles.coverAuthor) + 10.0
        val subtitle = if (recipeCount == 1) L10n.str(R.string.recipe_count_one) else L10n.str(R.string.recipe_count_many, recipeCount)
        y += centred(subtitle, Styles.coverSubtitle) + 22.0
        if (about.isNotBlank()) centred("“${about.trim()}”", Styles.coverAbout, CONTENT_WIDTH * 0.8)
    }

    private fun drawHeaderFooter(headerText: String?, pageNum: Int, totalPages: Int) {
        if (headerText != null) {
            TextBox(styled(headerText, Styles.runningHeader), CONTENT_WIDTH, Styles.runningHeader, maxLines = 1).draw(MARGIN, MARGIN - 4.0)
            fill(RULE_COLOR, MARGIN, MARGIN + 12.0, CONTENT_WIDTH, 0.75)
        }
        val footer = L10n.str(R.string.miga_page_x_x, pageNum, totalPages)
        TextBox(styled(footer, Styles.footer), CONTENT_WIDTH, Styles.footer, maxLines = 1).draw(MARGIN, PAGE_HEIGHT - MARGIN + 5.0)
    }

    /** The photo no larger than what fills [width] x [height] points at [IMAGE_PIXELS_PER_POINT]. */
    private fun photoForBox(uri: String, width: Double, height: Double): UIImage? =
        photo(uri, (max(width, height) * IMAGE_PIXELS_PER_POINT).toInt().coerceAtLeast(1) * if (width == height) 2 else 1)?.let { compressed(it) }

    /** As a JPEG, which is how the PDF keeps it: the plain pixels of every photo made a book weigh far too much. */
    private fun compressed(image: UIImage): UIImage = UIImageJPEGRepresentation(image, 0.85)?.let { UIImage.imageWithData(it) } ?: image

    /** [image] filling the box from its centre, without losing its shape. */
    private fun drawCropped(image: UIImage, x: Double, y: Double, width: Double, height: Double) {
        val (imageWidth, imageHeight) = image.pixels()
        val scale = max(width / imageWidth, height / imageHeight)
        val context = UIGraphicsGetCurrentContext()
        CGContextSaveGState(context)
        CGContextClipToRect(context, CGRectMake(x, y, width, height))
        image.drawInRect(CGRectMake(x + (width - imageWidth * scale) / 2, y + (height - imageHeight * scale) / 2, imageWidth * scale, imageHeight * scale))
        CGContextRestoreGState(context)
    }
}
