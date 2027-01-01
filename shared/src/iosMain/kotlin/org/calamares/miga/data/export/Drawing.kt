package org.calamares.miga.data.export

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.useContents
import org.calamares.miga.data.local.AppFiles
import org.calamares.miga.data.model.RichText
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSAttributedString
import platform.Foundation.NSData
import platform.Foundation.NSMutableAttributedString
import platform.Foundation.NSNumber
import platform.Foundation.appendAttributedString
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.ImageIO.CGImageSourceCreateThumbnailAtIndex
import platform.ImageIO.CGImageSourceCreateWithData
import platform.ImageIO.kCGImageSourceCreateThumbnailFromImageAlways
import platform.ImageIO.kCGImageSourceCreateThumbnailWithTransform
import platform.ImageIO.kCGImageSourceThumbnailMaxPixelSize
import platform.UIKit.NSFontAttributeName
import platform.UIKit.NSForegroundColorAttributeName
import platform.UIKit.NSKernAttributeName
import platform.UIKit.NSMutableParagraphStyle
import platform.UIKit.NSParagraphStyleAttributeName
import platform.UIKit.NSStrikethroughStyleAttributeName
import platform.UIKit.NSStringDrawingTruncatesLastVisibleLine
import platform.UIKit.NSStringDrawingUsesLineFragmentOrigin
import platform.UIKit.NSTextAlignmentCenter
import platform.UIKit.NSTextAlignmentLeft
import platform.UIKit.NSTextAlignmentRight
import platform.UIKit.NSUnderlineStyleSingle
import platform.UIKit.UIColor
import platform.UIKit.UIFont
import platform.UIKit.UIFontDescriptorTraitBold
import platform.UIKit.UIFontDescriptorTraitItalic
import platform.UIKit.UIImage
import platform.UIKit.UIRectFill
import platform.UIKit.boundingRectWithSize
import platform.UIKit.drawWithRect
import kotlin.math.ceil

/** What the PDF and the picture of a recipe share on iPhone: texts measured before they are drawn, colours and photos. */

internal enum class Align { START, CENTRE, END }

/** How a text looks. [lineGap] is the space between lines, as a part of the size of the letter. */
internal class TextStyle(
    val size: Double,
    val colour: Int = 0xFF000000.toInt(),
    val bold: Boolean = false,
    val italicSerif: Boolean = false,
    val align: Align = Align.START,
    val lineGap: Double = 0.15,
    val kerning: Double = 0.0
)

internal fun colour(argb: Int): UIColor = UIColor(
    red = (argb shr 16 and 0xFF) / 255.0,
    green = (argb shr 8 and 0xFF) / 255.0,
    blue = (argb and 0xFF) / 255.0,
    alpha = (argb ushr 24) / 255.0
)

private fun font(size: Double, bold: Boolean, italic: Boolean): UIFont {
    val plain = UIFont.systemFontOfSize(size)
    if (!bold && !italic) return plain
    val traits = (if (bold) UIFontDescriptorTraitBold else 0u) or (if (italic) UIFontDescriptorTraitItalic else 0u)
    return plain.fontDescriptor.fontDescriptorWithSymbolicTraits(traits)?.let { UIFont.fontWithDescriptor(it, size) } ?: plain
}

private fun attributes(style: TextStyle, bold: Boolean = style.bold, italic: Boolean = false, strike: Boolean = false, scale: Double = 1.0): Map<Any?, Any?> {
    val size = style.size * scale
    val paragraph = NSMutableParagraphStyle().apply {
        setLineSpacing(style.size * style.lineGap)
        setAlignment(
            when (style.align) {
                Align.START -> NSTextAlignmentLeft
                Align.CENTRE -> NSTextAlignmentCenter
                Align.END -> NSTextAlignmentRight
            }
        )
    }
    return buildMap {
        put(NSFontAttributeName, if (style.italicSerif) UIFont.fontWithName("Georgia-Italic", size) ?: font(size, false, true) else font(size, bold, italic))
        put(NSForegroundColorAttributeName, colour(style.colour))
        put(NSParagraphStyleAttributeName, paragraph)
        if (style.kerning != 0.0) put(NSKernAttributeName, NSNumber(double = size * style.kerning))
        if (strike) put(NSStrikethroughStyleAttributeName, NSNumber(long = NSUnderlineStyleSingle))
    }
}

@OptIn(BetaInteropApi::class)
internal fun styled(text: String, style: TextStyle): NSAttributedString = NSAttributedString.create(string = text, attributes = attributes(style))

/** [text] (see [RichText]) with its bold, italic and strikethrough, lists with bullets; [before] goes first, plain. */
@OptIn(BetaInteropApi::class)
internal fun rich(text: String, style: TextStyle, before: String = ""): NSAttributedString {
    val result = NSMutableAttributedString()
    fun add(piece: String, attributes: Map<Any?, Any?>) = result.appendAttributedString(NSAttributedString.create(string = piece, attributes = attributes))
    if (before.isNotEmpty()) add(before, attributes(style))
    RichText.blocks(text).forEachIndexed { index, block ->
        if (index > 0) add("\n", attributes(style))
        when (block.kind) {
            RichText.LineKind.BULLET -> add("•  ", attributes(style))
            RichText.LineKind.NUMBERED -> add("${block.number ?: 1}. ", attributes(style))
            else -> Unit
        }
        val heading = block.kind == RichText.LineKind.HEADING
        block.runs.forEach { run ->
            add(run.text, attributes(style, bold = style.bold || run.bold || heading, italic = run.italic, strike = run.strike, scale = if (heading) 1.15 else 1.0))
        }
    }
    return result
}

/** A text that knows its height in [width] before it is drawn; beyond [maxLines] it ends in "…". */
@OptIn(ExperimentalForeignApi::class)
internal class TextBox(private val text: NSAttributedString, private val width: Double, style: TextStyle, maxLines: Int = Int.MAX_VALUE) {
    private val limit = if (maxLines == Int.MAX_VALUE) 100_000.0 else ceil(maxLines * UIFont.systemFontOfSize(style.size).lineHeight + (maxLines - 1) * style.size * style.lineGap)
    private val options = NSStringDrawingUsesLineFragmentOrigin or NSStringDrawingTruncatesLastVisibleLine

    val height: Double = ceil(text.boundingRectWithSize(CGSizeMake(width, limit), options, null).useContents { size.height })

    /** Width of the text itself, for what is put next to it. */
    val textWidth: Double get() = ceil(text.boundingRectWithSize(CGSizeMake(width, limit), options, null).useContents { size.width })

    fun draw(x: Double, y: Double) = text.drawWithRect(CGRectMake(x, y, width, height), options, null)
}

@OptIn(ExperimentalForeignApi::class)
internal fun fill(argb: Int, x: Double, y: Double, width: Double, height: Double) {
    colour(argb).setFill()
    UIRectFill(CGRectMake(x, y, width, height))
}

/** The photo at [uri], upright and no larger than [maxPixels] on its long side: the whole photo of a camera is never in memory. */
@OptIn(ExperimentalForeignApi::class)
internal fun photo(uri: String, maxPixels: Int): UIImage? {
    val bytes = AppFiles.path(uri)?.let { NSData.dataWithContentsOfFile(it) } ?: return null
    val data = CFBridgingRetain(bytes)
    val source = CGImageSourceCreateWithData(data?.reinterpret(), null)
    CFRelease(data)
    source ?: return null
    val size = CFBridgingRetain(NSNumber(int = maxPixels))
    val options = CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
    CFDictionarySetValue(options, kCGImageSourceCreateThumbnailFromImageAlways, kCFBooleanTrue)
    CFDictionarySetValue(options, kCGImageSourceCreateThumbnailWithTransform, kCFBooleanTrue)
    CFDictionarySetValue(options, kCGImageSourceThumbnailMaxPixelSize, size)
    val image = CGImageSourceCreateThumbnailAtIndex(source, 0u, options)
    listOf(options, size, source).forEach { CFRelease(it) }
    image ?: return null
    return UIImage.imageWithCGImage(image).also { CGImageRelease(image) }
}

/** Width and height of [image] in its own pixels. */
@OptIn(ExperimentalForeignApi::class)
internal fun UIImage.pixels(): Pair<Double, Double> = size.useContents { width * scale to height * scale }
