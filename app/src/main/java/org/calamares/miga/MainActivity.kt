package org.calamares.miga

import androidx.compose.ui.graphics.Color
import org.calamares.miga.android.R as AndroidR
import org.calamares.miga.ui.SnowFall
import org.calamares.miga.ui.ChristmasSeason
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.WindowInsets
import org.calamares.miga.ui.components.AppVersionTag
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
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.delay
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import org.calamares.miga.data.ai.AiKeepAlive
import org.calamares.miga.data.model.ColorTheme
import org.calamares.miga.data.model.PhotoFrame
import org.calamares.miga.ui.theme.LocalPhotoFrame
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.calamares.miga.data.model.ThemeMode
import org.calamares.miga.data.share.AppShortcuts
import org.calamares.miga.data.share.BookFileIntents
import org.calamares.miga.data.share.RecipeLinkIntents
import org.calamares.miga.data.share.ShoppingIntents
import org.calamares.miga.ui.StartupGate
import org.calamares.miga.ui.navigation.Destinations
import org.calamares.miga.ui.navigation.MigaNavHost
import org.calamares.miga.ui.settings.SettingsSection
import org.calamares.miga.ui.welcome.WelcomeScreen
import org.calamares.miga.ui.security.BiometricAuthenticator
import org.calamares.miga.ui.theme.MigaTheme
import kotlinx.coroutines.launch

private const val PROMPTS_PREFS = "miga_prompts"
private const val KEY_ASKED_NOTIFICATIONS = "asked_notifications"

/** The start screen shows at least this long, then until the first screen has its content... */
private const val START_SCREEN_MIN_MILLIS = 900L

/** ...but never more than this beyond the minimum. */
private const val START_SCREEN_MAX_EXTRA_MILLIS = 2000L

private const val START_SCREEN_FADE_MILLIS = 300

class MainActivity : FragmentActivity() {
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // The return of "Connect with OpenRouter" is a link of its own, not shared text or a file.
        if (!OpenRouterConnect.handle(this, intent)) {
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
            if (!OpenRouterConnect.handle(this, intent)) {
                if (!RecipeLinkIntents.handle(intent)) ShoppingIntents.handle(intent)
                AppShortcuts.handle(intent)
                BookFileIntents.handle(this, intent)
                AiJobs.open(intent?.getStringExtra(AiJobs.EXTRA_OPEN_ROUTE))
            }
        }
        val settingsRepository = (application as MigaApp).settingsRepository
        setContent {
            val themeMode by settingsRepository.observeThemeMode().collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
            val darkTheme = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            val colorTheme by settingsRepository.observeColorTheme().collectAsStateWithLifecycle(initialValue = ColorTheme.DEFAULT)
            val photoFrame by settingsRepository.observePhotoFrame().collectAsStateWithLifecycle(initialValue = PhotoFrame.DEFAULT)
            val biometricLockEnabled by settingsRepository.observeBiometricLockEnabled().collectAsStateWithLifecycle(initialValue = null)
            // These start as null while the settings load; the splash stays on screen meanwhile so
            // neither the lock screen nor the content flashes.
            val onboardingDone by settingsRepository.observeOnboardingDone().collectAsStateWithLifecycle(initialValue = null)
            var welcomeDestination by remember { mutableStateOf<String?>(null) }
            var unlocked by remember { mutableStateOf(false) }
            val lifecycleOwner = LocalLifecycleOwner.current
            val scope = rememberCoroutineScope()

            // "Show the welcome again on the next start" (Settings > Help) is applied before the
            // first screen is chosen.
            var welcomeRequestApplied by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                settingsRepository.applyWelcomeRequest()
                welcomeRequestApplied = true
            }
            val settingsLoaded = welcomeRequestApplied && onboardingDone != null && biometricLockEnabled != null
            LaunchedEffect(settingsLoaded) {
                if (settingsLoaded) {
                    startScreenReady = true
                    // The welcome and lock screens have no data to wait for.
                    if (onboardingDone == false || biometricLockEnabled == true) StartupGate.contentReady()
                }
            }

            // Start screen (logo, name and slogan) over the first screen: shown for a moment and
            // until that screen has its content, with a limit so a slow start never hangs on it.
            // Not shown again when the activity is recreated (rotation, language change).
            val firstContentReady by StartupGate.ready.collectAsStateWithLifecycle()
            var minTimeElapsed by remember { mutableStateOf(savedInstanceState != null) }
            var timedOut by remember { mutableStateOf(savedInstanceState != null) }
            LaunchedEffect(Unit) {
                delay(START_SCREEN_MIN_MILLIS)
                minTimeElapsed = true
                delay(START_SCREEN_MAX_EXTRA_MILLIS)
                timedOut = true
            }
            val showStartScreen = !(minTimeElapsed && (firstContentReady || timedOut))

            // The first time an AI task runs, ask for the notification permission (Android 13+)
            // so its progress shows in the status bar and the user learns when it has finished.
            val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
            val aiRunning by AiKeepAlive.running.collectAsStateWithLifecycle()
            LaunchedEffect(aiRunning) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && aiRunning && shouldAskNotificationPermission()) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_STOP) unlocked = false
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            MigaTheme(darkTheme = darkTheme, colorTheme = colorTheme) { CompositionLocalProvider(LocalPhotoFrame provides photoFrame) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        when {
                            // Covered by the system splash screen until the settings load.
                            !settingsLoaded -> Unit
                            onboardingDone == false -> WelcomeScreen(
                                packsRoute = Destinations.PACKS_CATALOG_ROUTE,
                                backupRoute = Destinations.settingsSection(SettingsSection.BACKUP.id),
                                onFinish = { destination ->
                                    welcomeDestination = destination
                                    scope.launch { settingsRepository.setOnboardingDone() }
                                }
                            )
                            biometricLockEnabled == true && !unlocked -> LockScreen(
                                onUnlockClick = {
                                    scope.launch {
                                        if (BiometricAuthenticator.authenticate(this@MainActivity)) unlocked = true
                                    }
                                }
                            )
                            else -> MigaNavHost(initialRoute = welcomeDestination)
                        }
                        AnimatedVisibility(
                            visible = showStartScreen,
                            enter = EnterTransition.None,
                            exit = fadeOut(tween(START_SCREEN_FADE_MILLIS))
                        ) {
                            StartScreen()
                        }
                    }
                }
            } }
        }
    }
}

/**
 * Start screen: the app icon where the system splash screen left it, then the name and the
 * slogan, in the app's language.
 */
@Composable
private fun StartScreen() {
    val textAlpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) { textAlpha.animateTo(1f, tween(400)) }
    val christmas = ChristmasSeason.ON
    Box(modifier = Modifier.fillMaxSize().background(if (christmas) ChristmasSeason.Night else MaterialTheme.colorScheme.background)) {
        if (christmas) SnowFall(Modifier.fillMaxSize())
        // Same size as the system splash icon (a 160 dp circle), so the hand-over does not jump.
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(160.dp)
                .clip(CircleShape)
                .background(colorResource(if (christmas) AndroidR.color.splash_xmas_icon_background else AndroidR.color.launcher_icon_background)),
            contentAlignment = Alignment.Center
        ) {
            if (christmas) {
                Image(
                    painter = painterResource(AndroidR.drawable.ic_launcher_background_xmas),
                    contentDescription = null,
                    modifier = Modifier.requiredSize(240.dp)
                )
            }
            Image(
                painter = painterResource(if (christmas) AndroidR.drawable.ic_launcher_foreground_xmas else AndroidR.drawable.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier.requiredSize(240.dp)
            )
        }
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .offset(y = 150.dp)
                .alpha(textAlpha.value)
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Miga", style = MaterialTheme.typography.headlineMedium, color = if (christmas) Color.White else Color.Unspecified)
            Text(
                L10n.str(R.string.app_slogan),
                style = MaterialTheme.typography.bodyLarge,
                color = if (christmas) Color.White.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}

@Composable
private fun LockScreen(onUnlockClick: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize()) {
        LockContent(onUnlockClick)
        AppVersionTag(
            modifier = Modifier.align(Alignment.BottomEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp)
        )
    }
}

@Composable
private fun LockContent(onUnlockClick: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Filled.Fingerprint,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(64.dp).padding(bottom = 16.dp)
        )
        Text("Miga", style = MaterialTheme.typography.titleLarge)
        Text(
            text = L10n.str(R.string.unlock_app_continue),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp, bottom = 24.dp)
        )
        Button(onClick = onUnlockClick) { Text(L10n.str(R.string.unlock)) }
    }
}
