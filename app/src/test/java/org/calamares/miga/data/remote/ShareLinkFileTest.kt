package org.calamares.miga.data.remote

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.random.Random
import okio.buffer
import org.calamares.miga.ui.list.TestMigaApp
import org.calamares.miga.data.export.BackupCrypto
import org.calamares.miga.data.export.WrongBackupPasswordException
import org.calamares.miga.data.local.AppFiles
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = TestMigaApp::class)
class ShareLinkFileTest {

    @Test
    fun `a book encrypted for a link decrypts with its key only`() {
        val book = Random.nextBytes(300_000)
        val plain = AppFiles.cached("exports", "book.miga")
        AppFiles.write(plain, book)
        val key = ShareLinkClient.encrypt(plain, "$plain.enc")
        assertArrayEquals(book, open("$plain.enc", key))
        assertThrows(WrongBackupPasswordException::class.java) { open("$plain.enc", ShareLink.newKey()) }
    }

    private fun open(file: String, key: String): ByteArray =
        BackupCrypto.decrypt(AppFiles.source(file)!!, key.toCharArray()).buffer().use { it.readByteArray() }
}
