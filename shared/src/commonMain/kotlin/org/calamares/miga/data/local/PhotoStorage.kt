package org.calamares.miga.data.local

import kotlin.math.roundToInt
import okio.buffer
import okio.use


/**
 * Longest side of every photo stored by the app (book covers, recipe photos). Phone photos of 10-50
 * MP weigh several MB and are only ever shown as thumbnails or full screen on a phone.
 */
private const val MAX_PHOTO_DIMENSION = 1600
private const val JPEG_QUALITY = 92

/**
 * Size of a photo improved in the editor (see [PhotoStorage.saveOptimized]): enough for a sharp
 * full-screen view on any phone, at a quality where JPEG artefacts are not visible, so it weighs a
 * fraction of the original.
 */
private const val OPTIMIZED_PHOTO_DIMENSION = 1440
private const val OPTIMIZED_JPEG_QUALITY = 85

/**
 * Size and quality of the photos sent to an AI model (not the ones stored for display). Gemini
 * charges tokens per image tile, which depends on resolution, so images are not sent larger than
 * needed to read the text; 1280 px is plenty for printed or handwritten text in a cookbook photo.
 */
private const val MAX_VISION_DIMENSION = 1280
private const val VISION_JPEG_QUALITY = 80

/**
 * Stores the photos kept by the app in internal storage (`files/photos`) and prepares them; plain
 * reading, writing and deleting is in [AppFiles].
 */
object PhotoStorage {

    /** Opens a photo to edit it: upright and of a manageable size. */
    fun open(uri: String): PhotoBitmap? = openNear(uri, MAX_PHOTO_DIMENSION)?.within(MAX_PHOTO_DIMENSION)

    /**
     * Opens a photo upright, with its longest side near [maxDimension] or above it. The aspect
     * ratio is kept, so coordinates normalised on the copy sent to the AI also apply here.
     */
    fun openNear(uri: String, maxDimension: Int): PhotoBitmap? {
        val bytes = runCatching { AppFiles.source(uri)?.buffer()?.use { it.readByteArray() } }.getOrNull() ?: return null
        return openPhoto(bytes, maxDimension)
    }

    /** Smaller when its longest side is over [maxDimension]. */
    fun PhotoBitmap.within(maxDimension: Int): PhotoBitmap {
        val maxSide = maxOf(width, height)
        if (maxSide <= maxDimension) return this
        val scale = maxDimension.toFloat() / maxSide
        return scaled((width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1))
    }

    /**
     * Reads, straightens and downscales a photo and returns JPEG bytes ready to send to an AI
     * model, without writing to disk. Optimised for upload size (see [MAX_VISION_DIMENSION]), not
     * for display.
     */
    fun jpegToSend(uri: String, maxDimension: Int = MAX_VISION_DIMENSION): ByteArray? =
        openNear(uri, maxDimension)?.let { jpegToSend(it, maxDimension) }

    /** [photo] downscaled to [maxDimension] as JPEG bytes ready to send to an AI model. */
    fun jpegToSend(photo: PhotoBitmap, maxDimension: Int): ByteArray = photo.within(maxDimension).jpeg(VISION_JPEG_QUALITY)

    /** Stores [photo] in the app, downscaled when needed; null when it could not be written. */
    fun save(photo: PhotoBitmap): String? = AppFiles.savePhoto(photo.within(MAX_PHOTO_DIMENSION).jpeg(JPEG_QUALITY))

    /**
     * Stores [photo] at the size and quality a phone needs and no more (see
     * [OPTIMIZED_PHOTO_DIMENSION]), for photos the user asked to improve.
     */
    fun saveOptimized(photo: PhotoBitmap): String? = AppFiles.savePhoto(photo.within(OPTIMIZED_PHOTO_DIMENSION).jpeg(OPTIMIZED_JPEG_QUALITY))

    /**
     * Stores a photo downloaded from the web (JPEG, PNG, WebP...) like an improved one; null when
     * the bytes are not an image the system can read.
     */
    fun saveDownloaded(bytes: ByteArray): String? = openPhoto(bytes, OPTIMIZED_PHOTO_DIMENSION)?.let(::saveOptimized)
}
