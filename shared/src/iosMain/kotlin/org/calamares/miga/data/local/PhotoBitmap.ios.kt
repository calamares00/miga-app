package org.calamares.miga.data.local

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import org.calamares.miga.data.io.toNSData
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGColorSpaceCreateWithName
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGColorSpaceSRGB
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSNumber
import platform.ImageIO.CGImageSourceCreateThumbnailAtIndex
import platform.ImageIO.CGImageSourceCreateWithData
import platform.ImageIO.kCGImageSourceCreateThumbnailFromImageAlways
import platform.ImageIO.kCGImageSourceCreateThumbnailWithTransform
import platform.ImageIO.kCGImageSourceThumbnailMaxPixelSize

/** The system opens the photos (HEIC too, the iPhone camera's) and Skia, which comes with Compose, works on them. */
actual class PhotoBitmap(private val bitmap: Bitmap) {
    actual val width: Int get() = bitmap.width
    actual val height: Int get() = bitmap.height

    actual fun cropped(left: Int, top: Int, width: Int, height: Int): PhotoBitmap = drawn(width, height) {
        it.drawImage(Image.makeFromBitmap(bitmap), -left.toFloat(), -top.toFloat())
    }

    actual fun scaled(width: Int, height: Int): PhotoBitmap = drawn(width, height) {
        val from = Rect.makeWH(bitmap.width.toFloat(), bitmap.height.toFloat())
        val to = Rect.makeWH(width.toFloat(), height.toFloat())
        it.drawImageRect(Image.makeFromBitmap(bitmap), from, to, FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), null, true)
    }

    actual fun turned(degrees: Int): PhotoBitmap {
        val turn = degrees.mod(360)
        if (turn == 0) return this
        val sideways = turn % 180 != 0
        return drawn(if (sideways) height else width, if (sideways) width else height) {
            it.translate((if (sideways) height else width) / 2f, (if (sideways) width else height) / 2f)
            it.rotate(turn.toFloat())
            it.drawImage(Image.makeFromBitmap(bitmap), -width / 2f, -height / 2f)
        }
    }

    actual fun pixels(): IntArray {
        val bytes = checkNotNull(bitmap.readPixels(info(width, height)))
        fun part(at: Int) = bytes[at].toInt() and 0xFF
        return IntArray(width * height) { (part(it * 4 + 3) shl 24) or (part(it * 4) shl 16) or (part(it * 4 + 1) shl 8) or part(it * 4 + 2) }
    }

    actual fun jpeg(quality: Int): ByteArray =
        checkNotNull(Image.makeFromBitmap(bitmap).encodeToData(EncodedImageFormat.JPEG, quality)) { "No JPEG" }.bytes

    actual fun asImageBitmap(): ImageBitmap = bitmap.asComposeImageBitmap()

    private fun drawn(width: Int, height: Int, draw: (Canvas) -> Unit): PhotoBitmap {
        val result = Bitmap().apply { allocPixels(info(width, height)) }
        draw(Canvas(result))
        return PhotoBitmap(result.apply { setImmutable() })
    }
}

private fun info(width: Int, height: Int) = ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.PREMUL, ColorSpace.sRGB)

private fun photoOf(rgba: ByteArray, width: Int, height: Int) =
    PhotoBitmap(Bitmap().apply { installPixels(info(width, height), rgba, width * 4); setImmutable() })

actual fun photoOf(pixels: IntArray, width: Int, height: Int): PhotoBitmap {
    val bytes = ByteArray(pixels.size * 4)
    pixels.forEachIndexed { index, colour ->
        bytes[index * 4] = (colour shr 16).toByte()
        bytes[index * 4 + 1] = (colour shr 8).toByte()
        bytes[index * 4 + 2] = colour.toByte()
        bytes[index * 4 + 3] = (colour shr 24).toByte()
    }
    return photoOf(bytes, width, height)
}

@OptIn(ExperimentalForeignApi::class)
actual fun openPhoto(bytes: ByteArray, maxDimension: Int): PhotoBitmap? {
    if (bytes.isEmpty()) return null
    val data = CFBridgingRetain(bytes.toNSData())
    val source = CGImageSourceCreateWithData(data?.reinterpret(), null)
    CFRelease(data)
    source ?: return null
    val size = CFBridgingRetain(NSNumber(int = maxDimension))
    val options = CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
    CFDictionarySetValue(options, kCGImageSourceCreateThumbnailFromImageAlways, kCFBooleanTrue)
    // Upright, as the camera says it was held.
    CFDictionarySetValue(options, kCGImageSourceCreateThumbnailWithTransform, kCFBooleanTrue)
    CFDictionarySetValue(options, kCGImageSourceThumbnailMaxPixelSize, size)
    val image = CGImageSourceCreateThumbnailAtIndex(source, 0u, options)
    listOf(options, size, source).forEach { CFRelease(it) }
    image ?: return null
    return copyOf(image).also { CGImageRelease(image) }
}

@OptIn(ExperimentalForeignApi::class)
private fun copyOf(image: CGImageRef): PhotoBitmap? {
    val width = CGImageGetWidth(image).toInt()
    val height = CGImageGetHeight(image).toInt()
    val rgba = ByteArray(width * height * 4)
    val colours = CGColorSpaceCreateWithName(kCGColorSpaceSRGB)
    val drawn = rgba.usePinned { to ->
        val context = CGBitmapContextCreate(
            to.addressOf(0), width.convert(), height.convert(), 8u, (width * 4).convert(), colours, CGImageAlphaInfo.kCGImageAlphaPremultipliedLast.value
        )
        CGContextDrawImage(context, CGRectMake(0.0, 0.0, width.toDouble(), height.toDouble()), image)
        CGContextRelease(context)
        context != null
    }
    CGColorSpaceRelease(colours)
    return if (drawn) photoOf(rgba, width, height) else null
}
