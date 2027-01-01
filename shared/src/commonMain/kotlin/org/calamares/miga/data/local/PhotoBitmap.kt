package org.calamares.miga.data.local

import androidx.compose.ui.graphics.ImageBitmap

/** A photo opened to work on it. It never changes: each change gives another one. */
expect class PhotoBitmap {
    val width: Int
    val height: Int

    /** The rectangle from [left] and [top], which has to be inside. */
    fun cropped(left: Int, top: Int, width: Int, height: Int): PhotoBitmap

    fun scaled(width: Int, height: Int): PhotoBitmap

    /** Turned clockwise, in steps of 90 degrees. */
    fun turned(degrees: Int): PhotoBitmap

    /** The colours (0xAARRGGBB) from left to right and from top to bottom. */
    fun pixels(): IntArray

    fun jpeg(quality: Int): ByteArray

    fun asImageBitmap(): ImageBitmap
}

/** The photo with these [pixels], as [PhotoBitmap.pixels] gives them. */
expect fun photoOf(pixels: IntArray, width: Int, height: Int): PhotoBitmap

/**
 * Opens a photo already upright and in the usual colours (sRGB). A large one is made smaller while
 * it is read, so a 50 MP photo is never whole in memory: its longest side stays near [maxDimension],
 * maybe above it. Null when it is not an image the system can read.
 */
expect fun openPhoto(bytes: ByteArray, maxDimension: Int): PhotoBitmap?
