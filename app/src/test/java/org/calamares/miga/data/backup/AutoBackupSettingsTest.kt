package org.calamares.miga.data.backup

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.calamares.miga.MigaApp
import org.calamares.miga.data.export.LibraryImportParseResult
import org.calamares.miga.data.export.RecipeExporter
import org.calamares.miga.data.local.entity.RecipeBookEntity
import org.calamares.miga.data.model.emptyRecipeDraft
import org.calamares.miga.ui.list.TestMigaApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The automatic backup's settings and the backup it writes. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = TestMigaApp::class)
class AutoBackupSettingsTest {

    private val app: MigaApp = ApplicationProvider.getApplicationContext()
    private val settings = app.settingsRepository

    @Test
    fun `the settings are kept`() = runBlocking {
        val config = AutoBackupConfig(
            enabled = true,
            frequency = BackupFrequency.DAILY,
            folderUri = "content://com.android.externalstorage.documents/tree/primary%3ABackups",
            keep = 10,
            contents = BackupContents(serverBooks = false, packs = true, settings = false)
        )
        settings.setAutoBackupConfig(config)
        assertEquals(config, settings.observeAutoBackupConfig().first())
    }

    @Test
    fun `without a working Keystore the password is not stored, not even in plain text`() = runBlocking {
        // Robolectric has no AndroidKeyStore, like a phone whose Keystore fails.
        val password = "una-contraseña-larga".toCharArray()
        assertFalse(settings.setAutoBackupPassword(password))
        assertTrue("the password is wiped", password.all { it == '\u0000' })
        assertFalse(settings.observeAutoBackupConfig().first().encrypted)
        assertNull(settings.autoBackupPassword())
    }

    @Test
    fun `the backup it writes can be restored`() = runBlocking {
        val bookId = app.database.recipeBookDao().insert(RecipeBookEntity(uid = "auto-book", name = "Familia", coverPhotoUri = null, createdAt = 0L))
        app.repository.saveRecipe(emptyRecipeDraft(bookId).copy(name = "Paella"))
        val file = File(app.cacheDir, "miga-auto-test.zip")
        LibraryBackup.write(Uri.fromFile(file).toString(), BackupContents(), password = null)
        val parsed = RecipeExporter.parseLibraryImport(Uri.fromFile(file).toString())
        assertTrue("parse: $parsed", parsed is LibraryImportParseResult.Success)
        parsed as LibraryImportParseResult.Success
        assertTrue(parsed.dto.recipes.any { it.name == "Paella" })
        // The automatic backup's own settings never travel inside a backup.
        assertTrue(parsed.dto.settings?.strings.orEmpty().keys.none { it.startsWith("auto_backup") })
    }
}
