package org.calamares.miga.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureScreenRoboImage
import kotlinx.coroutines.runBlocking
import org.calamares.miga.MigaApp
import org.calamares.miga.data.backup.AutoBackupConfig
import org.calamares.miga.data.backup.BackupFrequency
import org.calamares.miga.ui.list.TestMigaApp
import org.calamares.miga.ui.settings.AutoBackupOptions
import org.calamares.miga.ui.settings.AutoBackupViewModel
import org.calamares.miga.ui.theme.MigaTheme
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The automatic backup settings, for review. Off in normal runs; recordRoborazziPlayDebug with MIGA_SHOTS_DIR. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = TestMigaApp::class, qualifiers = "es-rES-w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AutoBackupShotsTest {

    @get:Rule
    val compose = createComposeRule()

    private val out: String? = System.getenv("MIGA_SHOTS_DIR")
    private val app: MigaApp = ApplicationProvider.getApplicationContext()

    @Test
    fun autoBackup() {
        assumeTrue(out != null)
        runBlocking {
            app.settingsRepository.setAutoBackupConfig(AutoBackupConfig(enabled = true, frequency = BackupFrequency.WEEKLY, folderUri = "content://example/tree/Backups"))
            app.settingsRepository.recordAutoBackupSuccess("miga-auto-2026-12-01_030000.zip", System.currentTimeMillis() - 3 * 3_600_000L)
        }
        val viewModel = AutoBackupViewModel(app.autoBackup)
        compose.setContent {
            MigaTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) { AutoBackupOptions(app.autoBackup, onMessage = {}, viewModel = viewModel) }
                }
            }
        }
        compose.waitForIdle()
        Thread.sleep(800)
        captureScreenRoboImage("$out/30_auto_backup.png")
    }
}
