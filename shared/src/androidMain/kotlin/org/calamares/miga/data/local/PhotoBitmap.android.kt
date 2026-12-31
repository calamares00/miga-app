package org.calamares.miga.data.local

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorSpace
import android.graphics.Matrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

actual class PhotoBitmap(val bitmap: Bitmap) {
    actual val width: Int get() = bitmap.width
    actual val height: Int get() = bitmap.height

    actual fun cropped(left: Int, top: Int, width: Int, height: Int) = PhotoBitmap(Bitmap.createBitmap(bitmap, left, top, width, height))

    actual fun scaled(width: Int, height: Int) = PhotoBitmap(Bitmap.createScaledBitmap(bitmap, width, height, true))

    actual fun turned(degrees: Int): PhotoBitmap {
        if (degrees % 360 == 0) return this
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        return PhotoBitmap(Bitmap.createBitmap(bitmap, 0, 0, width, height, matrix, true))
    }

    actual fun pixels(): IntArray = IntArray(width * height).also { bitmap.getPixels(it, 0, width, 0, 0, width, height) }

    actual fun jpeg(quality: Int): ByteArray =
        ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()

    actual fun asImageBitmap(): ImageBitmap = bitmap.asImageBitmap()
}

actual fun photoOf(pixels: IntArray, width: Int, height: Int) =
    PhotoBitmap(Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888))

actual fun openPhoto(bytes: ByteArray, maxDimension: Int): PhotoBitmap? = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxDimension) sample *= 2
    val options = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
        // Phone cameras often shoot in a wider colour space (Display P3). The JPEG written
        // later carries no colour profile and is read as sRGB, so the colours are converted
        // here, by the decoder, instead of being reinterpreted and looking washed out.
        inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
    }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.let { PhotoBitmap(it).turned(exifRotation(bytes)) }
} catch (_: Exception) {
    null
} catch (_: OutOfMemoryError) {
    null
}

private fun exifRotation(bytes: ByteArray): Int = try {
    when (ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90
        ExifInterface.ORIENTATION_ROTATE_180 -> 180
        ExifInterface.ORIENTATION_ROTATE_270 -> 270
        else -> 0
    }
} catch (_: Exception) {
    0
}
