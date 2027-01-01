package org.calamares.miga.ui

import org.calamares.miga.ui.security.rememberAppLock
import org.calamares.miga.ui.common.iconPainter
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.WindowInsets
import org.calamares.miga.ui.components.AppVersionTag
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
import androidx.compose.ui.unit.dp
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
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.delay
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import org.calamares.miga.data.model.ColorTheme
import org.calamares.miga.data.model.PhotoFrame
import org.calamares.miga.ui.theme.LocalPhotoFrame
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.calamares.miga.data.model.ThemeMode
import org.calamares.miga.ui.navigation.Destinations
import org.calamares.miga.ui.navigation.MigaNavHost
import org.calamares.miga.ui.settings.SettingsSection
import org.calamares.miga.ui.welcome.WelcomeScreen
import org.calamares.miga.ui.theme.MigaTheme
import kotlinx.coroutines.launch
import org.calamares.miga.appServices
import org.calamares.miga.L10n
import org.calamares.miga.R

/** The start screen shows at least this long, then until the first screen has its content... */
private const val START_SCREEN_MIN_MILLIS = 900L

/** ...but never more than this beyond the minimum. */
private const val START_SCREEN_MAX_EXTRA_MILLIS = 2000L

private const val START_SCREEN_FADE_MILLIS = 300

/**
 * The whole app: its theme, the start screen, the welcome the first time, the lock and the screens.
 * [onSettingsLoaded] is called when it is known which of them comes first; until then there is
 * nothing to show. [restarted] when the system only made the window again (rotation, language).
 */
@Composable
fun MigaRoot(restarted: Boolean = false, onSettingsLoaded: () -> Unit = {}) {
    val settingsRepository = appServices.settingsRepository
    val appLock = rememberAppLock()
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
            onSettingsLoaded()
            // The welcome and lock screens have no data to wait for.
            if (onboardingDone == false || biometricLockEnabled == true) StartupGate.contentReady()
        }
    }

    // Start screen (logo, name and slogan) over the first screen: shown for a moment and
    // until that screen has its content, with a limit so a slow start never hangs on it.
    // Not shown again when the activity is recreated (rotation, language change).
    val firstContentReady by StartupGate.ready.collectAsStateWithLifecycle()
    var minTimeElapsed by remember { mutableStateOf(restarted) }
    var timedOut by remember { mutableStateOf(restarted) }
    LaunchedEffect(Unit) {
        delay(START_SCREEN_MIN_MILLIS)
        minTimeElapsed = true
        delay(START_SCREEN_MAX_EXTRA_MILLIS)
        timedOut = true
    }
    val showStartScreen = !(minTimeElapsed && (firstContentReady || timedOut))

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
                                if (appLock.unlock()) unlocked = true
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
                .background(if (christmas) Color(0xFF23597F) else Color(0xFF2D8257)),
            contentAlignment = Alignment.Center
        ) {
            if (christmas) {
                Image(
                    painter = iconPainter(R.drawable.ic_launcher_background_xmas),
                    contentDescription = null,
                    modifier = Modifier.requiredSize(240.dp)
                )
            }
            Image(
                painter = iconPainter(if (christmas) R.drawable.ic_launcher_foreground_xmas else R.drawable.ic_launcher_foreground),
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
