package org.calamares.miga.data.export

import kotlinx.cinterop.CValue
import kotlinx.cinterop.DoubleVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.set
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.data.io.IOException
import org.calamares.miga.data.model.Recipe
import org.calamares.miga.data.model.RecipeOrigin
import org.calamares.miga.data.model.RichText
import org.calamares.miga.data.model.displayText
import org.calamares.miga.data.model.formatDuration
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextClipToRect
import platform.CoreGraphics.CGContextDrawLinearGradient
import platform.CoreGraphics.CGContextRestoreGState
import platform.CoreGraphics.CGContextSaveGState
import platform.CoreGraphics.CGGradientCreateWithColorComponents
import platform.CoreGraphics.CGGradientRelease
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRect
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSData
import platform.UIKit.UIBezierPath
import platform.UIKit.UIGraphicsBeginImageContextWithOptions
import platform.UIKit.UIGraphicsEndImageContext
import platform.UIKit.UIGraphicsGetCurrentContext
import platform.UIKit.UIGraphicsGetImageFromCurrentImageContext
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import kotlin.math.max

private const val WIDTH = 1080.0
private const val PADDING = 72.0
private const val CONTENT_WIDTH = WIDTH - 2 * PADDING
private const val PHOTO_HEIGHT = 720.0
private const val BAND_HEIGHT = 260.0
private const val FOOTER_HEIGHT = 130.0

/** A very long recipe is cut here ("…") rather than producing an image phones refuse to show. */
private const val MAX_HEIGHT = 9000.0

private const val PAPER = 0xFFF7F8F4.toInt()
private const val INK = 0xFF1D2520.toInt()
private const val INK_SOFT = 0xFF5A645E.toInt()
private const val DIVIDER = 0xFFE1E5DE.toInt()
private const val WHITE = 0xFFFFFFFF.toInt()

/**
 * Draws a whole recipe as one tall image to share on social networks or messaging apps, the same
 * one the Android app draws (see its RecipeImageCard): the cover photo (or a band in the accent
 * colour), the name, the key facts, every ingredient and every step, and a small Miga signature.
 */
@OptIn(ExperimentalForeignApi::class)
internal object RecipeImageCard {

    /** Something to draw at a vertical offset, with its height known before drawing. */
    private class Block(val height: Double, val spacingBefore: Double, val draw: (y: Double) -> Unit)

    private fun style(size: Double, colour: Int, bold: Boolean = false, align: Align = Align.START, kerning: Double = 0.0) =
        TextStyle(size, colour, bold, align = align, lineGap = 0.12, kerning = kerning)

    /** The picture as a JPEG. */
    fun render(recipe: Recipe, accent: Int): NSData {
        val photo = recipe.coverPhotoUri?.let { photo(it, 2 * WIDTH.toInt()) }
        val headerHeight = if (photo != null) PHOTO_HEIGHT + 24.0 else BAND_HEIGHT + 56.0
        val blocks = contentBlocks(recipe, accent)

        val fullHeight = headerHeight + blocks.sumOf { it.spacingBefore + it.height } + 40.0 + FOOTER_HEIGHT
        val height = fullHeight.coerceAtMost(MAX_HEIGHT).toInt().toDouble()
        val truncated = fullHeight > MAX_HEIGHT

        UIGraphicsBeginImageContextWithOptions(CGSizeMake(WIDTH, height), true, 1.0)
        try {
            fill(PAPER, 0.0, 0.0, WIDTH, height)
            if (photo != null) {
                drawCropped(photo, WIDTH, PHOTO_HEIGHT)
                // Soft fade into the paper so the text below does not start on a hard edge.
                gradient(PAPER and 0x00FFFFFF, PAPER, 0.0, PHOTO_HEIGHT - 160.0, 0.0, PHOTO_HEIGHT, CGRectMake(0.0, PHOTO_HEIGHT - 160.0, WIDTH, 160.0))
            } else {
                gradient(accent, darker(accent), 0.0, 0.0, WIDTH, BAND_HEIGHT, CGRectMake(0.0, 0.0, WIDTH, BAND_HEIGHT))
            }

            val contentBottom = height - FOOTER_HEIGHT - 40.0
            var y = headerHeight
            for (block in blocks) {
                y += block.spacingBefore
                if (truncated && y + block.height > contentBottom - 60.0) {
                    val more = style(40.0, INK_SOFT)
                    TextBox(styled("…", more), CONTENT_WIDTH, more).draw(PADDING, y)
                    break
                }
                block.draw(y)
                y += block.height
            }
            drawFooter(accent, height)
            val image = UIGraphicsGetImageFromCurrentImageContext() ?: throw IOException("The picture was not drawn")
            return UIImageJPEGRepresentation(image, 0.92) ?: throw IOException("The picture was not drawn")
        } finally {
            UIGraphicsEndImageContext()
        }
    }

    private fun contentBlocks(recipe: Recipe, accent: Int): List<Block> {
        val blocks = mutableListOf<Block>()
        fun text(text: String, style: TextStyle, spacingBefore: Double, maxLines: Int = Int.MAX_VALUE) {
            val box = TextBox(styled(text, style), CONTENT_WIDTH, style, maxLines)
            blocks += Block(box.height, spacingBefore) { y -> box.draw(PADDING, y) }
        }
        fun divider(spacingBefore: Double) {
            blocks += Block(3.0, spacingBefore) { y -> fill(DIVIDER, PADDING, y, CONTENT_WIDTH, 3.0) }
        }

        // Category and origin, small and in the accent colour, above the name.
        val kicker = listOfNotNull(
            recipe.categoryName?.takeIf { it.isNotBlank() }?.uppercase(),
            RecipeOrigin.label(recipe.origin, recipe.originCountry)
        ).joinToString("  ·  ")
        if (kicker.isNotEmpty()) text(kicker, style(30.0, accent, bold = true, kerning = 0.06), 0.0, maxLines = 1)
        text(recipe.name, style(68.0, INK, bold = true), if (kicker.isNotEmpty()) 12.0 else 0.0, maxLines = 4)

        val facts = buildList {
            recipe.prepTimeMinutes?.takeIf { it > 0 }?.let { add("🔪 " + formatDuration(it)) }
            recipe.cookTimeMinutes?.takeIf { it > 0 }?.let { add("🔥 " + formatDuration(it)) }
            add("👥 " + recipe.servings)
            add(recipe.difficulty.label)
            recipe.rating?.let { add("★".repeat(it)) }
        }.joinToString("   ·   ")
        text(facts, style(34.0, INK_SOFT), 18.0)

        val ingredientGroups = recipe.ingredientGroups.filter { it.ingredients.isNotEmpty() }
        if (ingredientGroups.isNotEmpty()) {
            divider(30.0)
            text(L10n.str(R.string.ingredients), style(42.0, accent, bold = true), 30.0)
            val item = style(34.0, INK)
            ingredientGroups.forEach { group ->
                group.name?.let { text(it, style(34.0, INK, bold = true), 18.0) }
                group.ingredients.forEach { ingredient ->
                    val box = TextBox(styled(ingredient.displayText(), item), CONTENT_WIDTH - 36.0, item)
                    blocks += Block(box.height, 10.0) { y ->
                        circle(accent, PADDING + 9.0, y + 22.0, 7.0)
                        box.draw(PADDING + 36.0, y)
                    }
                }
            }
        }

        val stepGroups = recipe.stepGroups.filter { it.instructions.isNotEmpty() }
        if (stepGroups.isNotEmpty()) {
            divider(36.0)
            text(L10n.str(R.string.method), style(42.0, accent, bold = true), 30.0)
            val step = style(34.0, INK)
            val number = style(28.0, WHITE, bold = true, align = Align.CENTRE)
            stepGroups.forEach { group ->
                group.name?.let { text(it, style(34.0, INK, bold = true), 20.0) }
                group.instructions.forEachIndexed { index, instruction ->
                    val box = TextBox(styled(RichText.toPlainText(instruction), step), CONTENT_WIDTH - 70.0, step)
                    val digits = TextBox(styled("${index + 1}", number), 44.0, number, maxLines = 1)
                    blocks += Block(max(box.height, 46.0), 18.0) { y ->
                        circle(accent, PADDING + 22.0, y + 23.0, 22.0)
                        digits.draw(PADDING, y + 23.0 - digits.height / 2)
                        box.draw(PADDING + 70.0, y)
                    }
                }
            }
        }

        if (recipe.notes.isNotBlank()) {
            divider(36.0)
            text(L10n.str(R.string.notes), style(42.0, accent, bold = true), 30.0)
            text(RichText.toPlainText(recipe.notes), style(32.0, INK_SOFT), 14.0)
        }
        return blocks
    }

    /** "Miga" with the app's icon, at the bottom right, over a thin line. */
    private fun drawFooter(accent: Int, height: Double) {
        val top = height - FOOTER_HEIGHT
        fill(DIVIDER, PADDING, top, CONTENT_WIDTH, 2.0)
        val brand = style(40.0, accent, bold = true, align = Align.END)
        val name = TextBox(styled("Miga", brand), CONTENT_WIDTH, brand, maxLines = 1)
        name.draw(PADDING, top + (FOOTER_HEIGHT - name.height) / 2)
        // The icon of the start screen (Assets.xcassets of the app); a test has none.
        UIImage.imageNamed("LaunchLogo")?.drawInRect(CGRectMake(WIDTH - PADDING - name.textWidth - 14.0 - 64.0, top + (FOOTER_HEIGHT - 64.0) / 2, 64.0, 64.0))
        val signature = style(32.0, INK_SOFT)
        val words = TextBox(styled(L10n.str(R.string.image_card_signature), signature), CONTENT_WIDTH - 260.0, signature, maxLines = 1)
        words.draw(PADDING, top + (FOOTER_HEIGHT - words.height) / 2)
    }

    private fun circle(argb: Int, centreX: Double, centreY: Double, radius: Double) {
        colour(argb).setFill()
        UIBezierPath.bezierPathWithOvalInRect(CGRectMake(centreX - radius, centreY - radius, 2 * radius, 2 * radius)).fill()
    }

    /** From one colour at (x1, y1) to another at (x2, y2), inside [rect]. */
    private fun gradient(from: Int, to: Int, x1: Double, y1: Double, x2: Double, y2: Double, rect: CValue<CGRect>) = memScoped {
        val parts = allocArray<DoubleVar>(8)
        listOf(from, to).forEachIndexed { index, argb ->
            parts[index * 4] = (argb shr 16 and 0xFF) / 255.0
            parts[index * 4 + 1] = (argb shr 8 and 0xFF) / 255.0
            parts[index * 4 + 2] = (argb and 0xFF) / 255.0
            parts[index * 4 + 3] = (argb ushr 24) / 255.0
        }
        val space = CGColorSpaceCreateDeviceRGB()
        val colours = CGGradientCreateWithColorComponents(space, parts, null, 2u)
        val context = UIGraphicsGetCurrentContext()
        CGContextSaveGState(context)
        CGContextClipToRect(context, rect)
        CGContextDrawLinearGradient(context, colours, CGPointMake(x1, y1), CGPointMake(x2, y2), 0u)
        CGContextRestoreGState(context)
        CGGradientRelease(colours)
        CGColorSpaceRelease(space)
    }

    private fun darker(colour: Int): Int {
        val factor = 0.72
        val r = ((colour shr 16 and 0xFF) * factor).toInt()
        val g = ((colour shr 8 and 0xFF) * factor).toInt()
        val b = ((colour and 0xFF) * factor).toInt()
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    /** [image] filling [width] x [height] from the top left corner of the picture, cut from its centre. */
    private fun drawCropped(image: UIImage, width: Double, height: Double) {
        val (imageWidth, imageHeight) = image.pixels()
        val scale = max(width / imageWidth, height / imageHeight)
        val context = UIGraphicsGetCurrentContext()
        CGContextSaveGState(context)
        CGContextClipToRect(context, CGRectMake(0.0, 0.0, width, height))
        image.drawInRect(CGRectMake((width - imageWidth * scale) / 2, (height - imageHeight * scale) / 2, imageWidth * scale, imageHeight * scale))
        CGContextRestoreGState(context)
    }
}
