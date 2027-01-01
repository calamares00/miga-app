package org.calamares.miga.ui.common

import platform.UIKit.UIApplicationOpenSettingsURLString
import org.calamares.miga.data.local.AppFiles
import platform.UIKit.popoverPresentationController
import platform.UIKit.UIActivityViewController
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import platform.Foundation.NSURL
import platform.UIKit.UIAlertController
import platform.UIKit.UIAlertControllerStyleAlert
import platform.UIKit.UIApplication
import platform.UIKit.UIPasteboard
import platform.UIKit.UIViewController

actual fun openUrl(url: String): Boolean {
    val address = NSURL.URLWithString(url) ?: return false
    val app = UIApplication.sharedApplication
    // Asking about other schemes than these needs them listed in Info.plist.
    if (!app.canOpenURL(address)) return false
    app.openURL(address, emptyMap<Any?, Any>(), null)
    return true
}

actual fun copyText(text: String, notice: String?) {
    UIPasteboard.generalPasteboard.string = text
    if (notice != null) showNotice(notice)
}

actual fun pasteText(): String? = UIPasteboard.generalPasteboard.string

actual fun shareText(text: String, subject: String, title: String) = share(text)

actual fun shareFile(uri: String, mimeType: String, title: String) {
    AppFiles.path(uri)?.let { share(NSURL.fileURLWithPath(it)) }
}

private fun share(item: Any) {
    val panel = UIActivityViewController(listOf(item), null)
    // On iPad the panel is a bubble that has to come out of somewhere.
    val screen = topController() ?: return
    panel.popoverPresentationController?.sourceView = screen.view
    screen.presentViewController(panel, true, null)
}

/** An iPhone has no toasts: an alert without buttons that closes itself. */
actual fun showNotice(text: String) {
    MainScope().launch(Dispatchers.Main) {
        val alert = UIAlertController.alertControllerWithTitle(null, text, UIAlertControllerStyleAlert)
        topController()?.presentViewController(alert, true, null) ?: return@launch
        delay(2.seconds)
        alert.dismissViewControllerAnimated(true, null)
    }
}

/** The view controller in front, which presents what goes over the app. */
@Suppress("DEPRECATION") // keyWindow: the app has a single window.
internal fun topController(): UIViewController? {
    var top = UIApplication.sharedApplication.keyWindow?.rootViewController
    while (top?.presentedViewController != null) top = top.presentedViewController
    return top
}

actual fun clearClipboard() {
    UIPasteboard.generalPasteboard.items = emptyList<Any>()
}

actual fun openAppSettings() {
    openUrl(UIApplicationOpenSettingsURLString)
}
