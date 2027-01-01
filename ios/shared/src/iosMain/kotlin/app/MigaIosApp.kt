package org.calamares.miga

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.window.ComposeUIViewController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.cinterop.ExperimentalForeignApi
import org.calamares.miga.data.ai.OpenRouterConnect
import org.calamares.miga.data.model.ThemeMode
import org.calamares.miga.data.remote.ShareLink
import org.calamares.miga.data.share.BookFiles
import org.calamares.miga.data.share.IncomingBookFile
import org.calamares.miga.data.share.NewRecipeRequest
import org.calamares.miga.ui.MigaRoot
import org.calamares.miga.ui.common.StatusBar
import org.calamares.miga.ui.common.setUpPhotos
import platform.Foundation.NSBundle
import platform.UIKit.UIStatusBarStyle
import platform.UIKit.UIStatusBarStyleDefault
import platform.UIKit.UIStatusBarStyleLightContent
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIViewAutoresizingFlexibleHeight
import platform.UIKit.UIViewAutoresizingFlexibleWidth
import platform.UIKit.UIViewController
import platform.UIKit.addChildViewController
import platform.UIKit.didMoveToParentViewController

/**
 * Called from Swift as the app starts, before it finishes doing so: with a screen or, when the
 * system gives it a turn in the background (see BackgroundWork), without one.
 */
@Suppress("unused")
fun startMiga() {
    L10n.source = AppLocale
    AppInfo.version = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString")?.toString().orEmpty()
    AppInfo.versionCode = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleVersion")?.toString()?.toIntOrNull() ?: 0
    appServices = IosServices
    setUpPhotos()
    IosServices.start()
    BackgroundWork.register()
}

/** The app's screen, for Swift (see iosApp/MigaApp.swift). */
@Suppress("FunctionName", "unused")
fun MainViewController(): UIViewController {
    lateinit var screen: MigaViewController
    val content = ComposeUIViewController {
        MigaRoot()
        // The dark or light theme chosen in the app, for the status bar and what the system draws (keyboard, pickers).
        val theme by IosServices.settingsRepository.observeThemeMode().collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
        LaunchedEffect(theme) {
            screen.overrideUserInterfaceStyle = when (theme) {
                ThemeMode.SYSTEM -> UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
                ThemeMode.LIGHT -> UIUserInterfaceStyle.UIUserInterfaceStyleLight
                ThemeMode.DARK -> UIUserInterfaceStyle.UIUserInterfaceStyleDark
            }
        }
        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    // Coming to the app: the automatic backup, if one is owed (the system may not have given it a turn).
                    Lifecycle.Event.ON_START -> IosServices.backUpIfDue()
                    Lifecycle.Event.ON_STOP -> {
                        // Leaving the app: deletions still offering "Undo" happen now (see PendingDeletions).
                        IosServices.repository.pendingDeletions.commitAll()
                        BackgroundWork.schedule()
                    }
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
    }
    screen = MigaViewController(content)
    StatusBar.onChange = { screen.setNeedsStatusBarAppearanceUpdate() }
    return screen
}

/** Holds the Compose screen and gives it the status bar it asks for: white over the photo viewer. */
private class MigaViewController(private val content: UIViewController) : UIViewController(nibName = null, bundle = null) {
    @OptIn(ExperimentalForeignApi::class)
    override fun viewDidLoad() {
        super.viewDidLoad()
        addChildViewController(content)
        content.view.setFrame(view.bounds)
        content.view.autoresizingMask = UIViewAutoresizingFlexibleWidth or UIViewAutoresizingFlexibleHeight
        view.addSubview(content.view)
        content.didMoveToParentViewController(this)
    }

    override fun preferredStatusBarStyle(): UIStatusBarStyle =
        if (StatusBar.light) UIStatusBarStyleLightContent else UIStatusBarStyleDefault
}

/** The shortcuts of a long press on the app's icon (see UIApplicationShortcutItems in Info.plist). */
@Suppress("unused") // Called from Swift.
fun openShortcut(type: String): Boolean {
    if (type != "org.calamares.miga.new-recipe") return false
    NewRecipeRequest.post()
    return true
}

/** What the app is opened with: the return of "Connect with OpenRouter", a book's link or a Miga file. */
@Suppress("unused") // Called from Swift.
fun openInMiga(address: String) {
    if (OpenRouterConnect.open(address)) return
    val link = ShareLink.parse(address)
    when {
        link != null -> BookFiles.post(IncomingBookFile.Link(link))
        address.startsWith("file:") -> BookFiles.post(IncomingBookFile.Ready(address))
    }
}
