package org.calamares.miga.data.local

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the app keeps on an iPhone outside the database. The Keychain needs an app, so it is not here. */
class StorageTest {
    @Test
    fun `a photo is written and read and deleted`() {
        val uri = assertNotNull(AppFiles.savePhoto(byteArrayOf(1, 2, 3)))
        assertTrue(uri.startsWith("app:photos/"), uri)
        assertContentEquals(byteArrayOf(1, 2, 3), AppFiles.read(uri))
        assertEquals(3L, AppFiles.size(uri))
        AppFiles.delete(uri)
        assertNull(AppFiles.read(uri))
        assertEquals(0L, AppFiles.size(uri))
        assertNull(AppFiles.read("https://example.org/x.jpg"))
    }

    @Test
    fun `small values are kept and removed`() {
        val prefs = SmallPrefs("test")
        assertFalse(prefs.boolean("b"))
        assertEquals(emptySet(), prefs.strings("set"))
        prefs.put("b", true)
        prefs.put("s", "pan")
        prefs.put("set", setOf("a", "b"))
        assertTrue(SmallPrefs("test").boolean("b"))
        assertEquals("pan", prefs.string("s"))
        assertEquals(setOf("a", "b"), prefs.strings("set"))
        assertNull(SmallPrefs("other").string("s"))
        listOf("b", "s", "set").forEach(prefs::remove)
        assertNull(prefs.string("s"))
        assertFalse(prefs.boolean("b"))
    }

    @Test
    fun `sealed text opens only whole and with its key`() {
        val key = randomBytes(SealedText.KEY_BYTES)
        for (text in listOf("", "token", "ñandú 🍞 ".repeat(50))) {
            val sealed = SealedText.seal(text, key)
            assertEquals(text, SealedText.open(sealed, key))
            assertNotEquals(sealed, SealedText.seal(text, key), "each time with another vector")
            assertNull(SealedText.open(sealed, randomBytes(SealedText.KEY_BYTES)))
            val changed = (if (sealed[0] == 'A') 'B' else 'A') + sealed.drop(1)
            assertNull(SealedText.open(changed, key))
        }
    }
}
