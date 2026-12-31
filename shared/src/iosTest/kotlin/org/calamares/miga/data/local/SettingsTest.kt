package org.calamares.miga.data.local

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okio.Path.Companion.toPath
import org.calamares.miga.data.ai.AiProvider
import org.calamares.miga.data.ai.aiCandidates
import org.calamares.miga.data.model.ThemeMode
import platform.Foundation.NSTemporaryDirectory

/** The settings in a file of an iPhone. */
class SettingsTest {
    private val file = "${NSTemporaryDirectory()}${Uuid.random()}.preferences_pb".toPath()
    private val settings = SettingsRepository(PreferenceDataStoreFactory.createWithPath { file })

    @Test
    fun `settings are kept and go into a backup`() = runBlocking {
        settings.setThemeMode(ThemeMode.DARK)
        settings.setApiKey(AiProvider.GEMINI, " key ")
        assertEquals(ThemeMode.DARK, settings.observeThemeMode().first())
        // Encrypted in the app; without its Keychain, as here, kept as it is.
        assertEquals("key", settings.aiCandidates().single().apiKey)
        val backup = settings.exportForBackup()
        assertEquals("DARK", backup.strings["theme_mode"])
        assertTrue(backup.strings.values.none { "key" in it })
        assertTrue(settings.listAvailableChangelogVersionCodes().isEmpty())
    }
}
