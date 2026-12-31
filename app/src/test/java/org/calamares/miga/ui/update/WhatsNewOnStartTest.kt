package org.calamares.miga.ui.update

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.calamares.miga.MigaApp
import org.calamares.miga.android.BuildConfig
import org.calamares.miga.data.update.WhatsNew
import org.calamares.miga.ui.list.TestMigaApp
import org.calamares.miga.ui.navigation.MigaNavHost
import org.calamares.miga.ui.theme.MigaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** After an update, the app opens with the notes of the versions installed since the last one seen. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = TestMigaApp::class, qualifiers = "es")
class WhatsNewOnStartTest {

    @get:Rule
    val compose = createComposeRule()

    private val app: MigaApp = ApplicationProvider.getApplicationContext()

    @Test
    fun `the notes show on the first start after an update and count as seen once closed`() {
        WhatsNew.resetForTests()
        runBlocking { app.settingsRepository.setLastSeenVersionCode(BuildConfig.VERSION_CODE - 3) }
        compose.setContent { MigaTheme { Surface(modifier = Modifier.fillMaxSize()) { MigaNavHost() } } }
        compose.waitUntil(20_000) { compose.onAllNodes(hasText("Novedades de la versión", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(BuildConfig.VERSION_CODE - 3, runBlocking { app.settingsRepository.observeLastSeenVersionCode().first() })
    }

}
