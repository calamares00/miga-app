package org.calamares.miga.ui.common

import kotlinx.cinterop.useContents
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.jetbrains.skia.Image
import platform.CoreGraphics.CGAffineTransformMakeScale
import platform.CoreGraphics.CGRectMake
import platform.CoreImage.CIContext
import platform.CoreImage.CIFilter
import platform.CoreImage.CIImage
import platform.CoreImage.kCIContextUseSoftwareRenderer
import platform.CoreImage.createCGImage
import platform.CoreImage.filterWithName
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.dataUsingEncoding
import platform.Foundation.setValue
import platform.UIKit.UIImage
import platform.UIKit.UIImagePNGRepresentation
import platform.posix.memcpy

/** Reading codes with the camera is not on iPhone yet. */
@Composable
actual fun rememberCodeScanner(kind: CodeKind, prompt: String, onCode: (String) -> Unit): () -> Unit =
    { showNotice(L10n.str(R.string.no_camera_app)) }

@OptIn(ExperimentalForeignApi::class)
actual fun qrImage(text: String, sizePx: Int): ImageBitmap? {
    val small = qrModules(text) ?: return null
    val scale = sizePx / small.extent.useContents { size.width }
    // Sampled to the nearest: the edges stay sharp.
    val large = small.imageBySamplingNearest().imageByApplyingTransform(CGAffineTransformMakeScale(scale, scale))
    // Drawn by the processor: such a small image needs no graphics card, which is not always there.
    val context = CIContext.contextWithOptions(mapOf<Any?, Any>(kCIContextUseSoftwareRenderer to true))
    val image = context.createCGImage(large, CGRectMake(0.0, 0.0, sizePx.toDouble(), sizePx.toDouble())) ?: return null
    val png = UIImagePNGRepresentation(UIImage.imageWithCGImage(image)) ?: return null
    return Image.makeFromEncoded(png.toByteArray()).toComposeImageBitmap()
}

/** The code with one pixel per module and its white margin; null when the text is too long. */
@Suppress("CAST_NEVER_SUCCEEDS") // Kotlin/Native bridges String and NSString; the compiler does not know.
internal fun qrModules(text: String): CIImage? {
    val filter = CIFilter.filterWithName("CIQRCodeGenerator") ?: return null
    filter.setValue((text as NSString).dataUsingEncoding(NSUTF8StringEncoding), forKey = "inputMessage")
    filter.setValue("M", forKey = "inputCorrectionLevel")
    return filter.outputImage
}

@OptIn(ExperimentalForeignApi::class)
private fun NSData.toByteArray(): ByteArray =
    ByteArray(length.toInt()).also { copy -> if (copy.isNotEmpty()) copy.usePinned { memcpy(it.addressOf(0), bytes, length) } }
