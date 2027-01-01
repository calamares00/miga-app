package org.calamares.miga

import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.window.ComposeUIViewController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.calamares.miga.data.ai.OpenRouterConnect
import org.calamares.miga.data.remote.ShareLink
import org.calamares.miga.data.share.BookFiles
import org.calamares.miga.data.share.IncomingBookFile
import org.calamares.miga.ui.MigaRoot
import org.calamares.miga.ui.common.setUpPhotos
import platform.Foundation.NSBundle
import platform.UIKit.UIViewController

/** Entry point from Swift (see iosApp/MigaApp.swift). */
@Suppress("FunctionName", "unused")
fun MainViewController(): UIViewController {
    L10n.source = AppLocale
    AppInfo.version = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString")?.toString().orEmpty()
    AppInfo.versionCode = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleVersion")?.toString()?.toIntOrNull() ?: 0
    appServices = IosServices
    setUpPhotos()
    IosServices.start()
    return ComposeUIViewController {
        MigaRoot()
        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner) {
            // Leaving the app: deletions still offering "Undo" happen now (see PendingDeletions).
            val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) IosServices.repository.pendingDeletions.commitAll() }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
    }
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
