package org.calamares.miga

import org.calamares.miga.ui.MigaRoot
import androidx.core.content.edit
import org.calamares.miga.data.ai.OpenRouterConnect
import org.calamares.miga.data.ai.AiJobs
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import org.calamares.miga.data.ai.AiKeepAlive
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.calamares.miga.data.share.AppShortcuts
import org.calamares.miga.data.share.BookFileIntents
import org.calamares.miga.data.share.RecipeLinkIntents
import org.calamares.miga.data.share.ShoppingIntents
import kotlinx.coroutines.launch

private const val PROMPTS_PREFS = "miga_prompts"
private const val KEY_ASKED_NOTIFICATIONS = "asked_notifications"

class MainActivity : FragmentActivity() {
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // The return of "Connect with OpenRouter" is a link of its own, not shared text or a file.
        if (!OpenRouterConnect.open(intent.dataString)) {
            if (!RecipeLinkIntents.handle(intent)) ShoppingIntents.handle(intent)
            AppShortcuts.handle(intent)
            BookFileIntents.handle(this, intent)
            AiJobs.open(intent.getStringExtra(AiJobs.EXTRA_OPEN_ROUTE))
        }
    }

    override fun onStop() {
        super.onStop()
        // Leaving the app: deletions still offering "Undo" happen now, or a recipe deleted just
        // before could come back if Android closes the app (see PendingDeletions).
        if (!isChangingConfigurations) (application as MigaApp).repository.pendingDeletions.commitAll()
    }

    /** True once, on Android 13+, when notifications are not allowed yet; later calls return false. */
    private fun shouldAskNotificationPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return false
        val prefs = getSharedPreferences(PROMPTS_PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_ASKED_NOTIFICATIONS, false)) return false
        prefs.edit { putBoolean(KEY_ASKED_NOTIFICATIONS, true) }
        return true
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    /**
     * Set once the settings that decide the first screen (welcome, lock or books) have loaded;
     * until then the system splash screen stays, so no screen is shown just to be replaced.
     */
    @Volatile
    private var startScreenReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        // The system splash only lasts until the settings load; the start screen below follows.
        installSplashScreen().setKeepOnScreenCondition { !startScreenReady }
        super.onCreate(savedInstanceState)
        // App language changed in the system settings (Android 13+) with the app running.
        if (AppLocale.changedOutside(this)) {
            AppLocale.restart(this)
            return
        }
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            // The return of "Connect with OpenRouter" is a link of its own, not shared text or a file.
            if (!OpenRouterConnect.open(intent?.dataString)) {
                if (!RecipeLinkIntents.handle(intent)) ShoppingIntents.handle(intent)
                AppShortcuts.handle(intent)
                BookFileIntents.handle(this, intent)
                AiJobs.open(intent?.getStringExtra(AiJobs.EXTRA_OPEN_ROUTE))
            }
        }
        setContent {
            MigaRoot(restarted = savedInstanceState != null, onSettingsLoaded = { startScreenReady = true })

            // The first time an AI task runs, ask for the notification permission (Android 13+)
            // so its progress shows in the status bar and the user learns when it has finished.
            val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
            val aiRunning by AiKeepAlive.running.collectAsStateWithLifecycle()
            LaunchedEffect(aiRunning) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && aiRunning && shouldAskNotificationPermission()) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
    }
}
