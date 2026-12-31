package org.calamares.miga.data.local

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PhotoBitmapTest {
    private val red = 0xFFFF0000.toInt()
    private val green = 0xFF00FF00.toInt()
    private val blue = 0xFF0000FF.toInt()

    @Test
    fun thePixelsComeBackAsTheyWent() {
        val pixels = intArrayOf(red, green, blue, blue, green, red)
        assertContentEquals(pixels, photoOf(pixels, 3, 2).pixels())
    }

    @Test
    fun aPieceIsCutOut() {
        val photo = photoOf(intArrayOf(red, green, blue, blue, green, red), 3, 2).cropped(1, 0, 2, 2)
        assertContentEquals(intArrayOf(green, blue, green, red), photo.pixels())
    }

    @Test
    fun itTurnsClockwise() {
        val photo = photoOf(intArrayOf(red, green, blue), 3, 1)
        val turned = photo.turned(90)
        assertEquals(1 to 3, turned.width to turned.height)
        assertContentEquals(intArrayOf(red, green, blue), turned.pixels())
        assertContentEquals(intArrayOf(blue, green, red), photo.turned(180).pixels())
        assertContentEquals(intArrayOf(blue, green, red), photo.turned(-90).pixels())
    }

    @Test
    fun aLargePhotoIsMadeSmallerWhileItIsRead() {
        val width = 400
        val jpeg = photoOf(IntArray(width * 200) { if (it % width < width / 2) red else blue }, width, 200).jpeg(90)
        val photo = assertNotNull(openPhoto(jpeg, 100))
        assertEquals(100 to 50, photo.width to photo.height)
        assertNear(red, photo.pixels()[25 * 100 + 10])
        assertNear(blue, photo.pixels()[25 * 100 + 90])
    }

    @Test
    fun whatIsNotAPhotoIsNotOpened() {
        assertNull(openPhoto(byteArrayOf(), 100))
        assertNull(openPhoto("not a photo".encodeToByteArray(), 100))
    }

    private fun assertNear(expected: Int, actual: Int) = listOf(16, 8, 0).forEach { shift ->
        val difference = abs(((expected shr shift) and 0xFF) - ((actual shr shift) and 0xFF))
        assertTrue(difference < 12, "expected ${expected.toUInt().toString(16)}, was ${actual.toUInt().toString(16)}")
    }
}
