package org.calamares.miga.data.stats

import org.junit.Assert.assertEquals
import org.junit.Test

class StorageUsageTest {

    private val now = 1_800_000_000_000L

    @Test
    fun `unused photos are the old ones nothing references`() {
        val day = StorageUsageScanner.UNUSED_PHOTO_MIN_AGE_MILLIS
        val referenced = StorageUsageScanner.referencedNames(listOf("file:///data/user/0/app/files/photos/a.jpg", null, "https://x/b.jpg"))
        assertEquals(setOf("a.jpg"), referenced)
        val photos = listOf(
            PhotoFileInfo("a.jpg", 10, now - 2 * day),
            PhotoFileInfo("b.jpg", 20, now - 2 * day),
            PhotoFileInfo("c.jpg", 30, now - 1000)
        )
        assertEquals(listOf("b.jpg"), StorageUsageScanner.unusedPhotos(photos, referenced, now).map { it.name })
    }
}
