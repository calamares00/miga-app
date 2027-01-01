package org.calamares.miga.data.local

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import okio.use
import org.calamares.miga.data.export.BackupCrypto
import org.calamares.miga.data.io.ZipReader
import org.calamares.miga.data.io.ZipWriter
import org.calamares.miga.data.stats.StorageUsageScanner

class AppFilesStreamTest {

    @Test
    fun anEncryptedCopyWithAPhotoGoesAndComesBack() {
        val photo = ByteArray(300_000) { (it * 7).toByte() }
        val file = AppFiles.cached("exports", "copia ñ.zip")
        val password = "contraseña".toCharArray()
        ZipWriter(BackupCrypto.encrypt(assertNotNull(AppFiles.sink(file)), password, iterations = 1000)).use { it.add("0.jpg", photo) }
        assertTrue(AppFiles.size(file) > 0)

        val zip = ZipReader(BackupCrypto.decrypt(assertNotNull(AppFiles.source(file)), password))
        assertEquals("0.jpg", zip.next())
        val saved = assertNotNull(AppFiles.savePhoto(zip.content()))
        assertNull(zip.next())
        zip.close()
        assertContentEquals(photo, AppFiles.read(saved))

        val usage = StorageUsageScanner.scan(setOf(saved.substringAfterLast('/')), now = 0)
        assertTrue(usage.photosBytes >= photo.size)
        assertTrue(usage.cacheBytes > 0)
        AppFiles.delete(saved)
        AppFiles.delete(file)
        assertNull(AppFiles.source(file))
    }
}
