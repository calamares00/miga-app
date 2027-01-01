package org.calamares.miga.ui.update

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.calamares.miga.MainActivity
import org.calamares.miga.MigaApp
import org.calamares.miga.android.BuildConfig
import org.calamares.miga.data.update.WhatsNew
import org.calamares.miga.ui.list.TestMigaApp
import kotlinx.coroutines.flow.first
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The same through MainActivity, with its start screen, welcome and lock checks. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = TestMigaApp::class, qualifiers = "es")
class WhatsNewActivityTest {

    private val app: MigaApp = ApplicationProvider.getApplicationContext()

    init {
        WhatsNew.resetForTests()
        runBlocking {
            app.settingsRepository.setOnboardingDone()
            app.settingsRepository.setLastSeenVersionCode(BuildConfig.VERSION_CODE - 3)
        }
    }

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun notesShown() = compose.onAllNodes(hasText("Novedades de la versión", substring = true)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun `MainActivity opens with the notes after an update, and only the button closes them`() {
        compose.waitUntil(20_000) { notesShown() }
        // Back (or a tap outside), as easily happens right after Google Play's update screen. It
        // goes to the focused window, the dialog, as a real key press does: sending it to the
        // activity underneath could start closing it, which hides the notes depending on timing.
        compose.waitForIdle()
        Espresso.pressBackUnconditionally()
        compose.waitForIdle()
        assertTrue(notesShown())
        compose.onNode(hasText("Entendido")).performClick()
        compose.waitUntil(5_000) { !notesShown() }
        // The version is saved in the background, possibly after the dialog has gone.
        compose.waitUntil(5_000) {
            runBlocking { app.settingsRepository.observeLastSeenVersionCode().first() } == BuildConfig.VERSION_CODE
        }
    }
}
