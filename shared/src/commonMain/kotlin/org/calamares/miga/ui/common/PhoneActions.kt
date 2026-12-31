package org.calamares.miga.ui.common

/** Opens an address in the app the phone has for it: a web page, "mailto:"... False when there is none. */
expect fun openUrl(url: String): Boolean

/**
 * Opens a link in the browser. Only http and https: a recipe can come from anyone (shared,
 * imported), and other schemes could open apps or files.
 */
fun openWebLink(url: String) {
    val address = url.trim()
    if (address.substringBefore("://", "").lowercase() in setOf("http", "https")) openUrl(address)
}

/** Copies [text] to the clipboard. [notice] is shown on the phones that say nothing themselves. */
expect fun copyText(text: String, notice: String? = null)

/** A short message over the app, which goes away on its own. */
expect fun showNotice(text: String)

/** The text in the clipboard; null without one. */
expect fun pasteText(): String?

/** Offers the apps [text] can be sent with. [subject] goes to those that have one (mail); [title] names the panel on Android. */
expect fun shareText(text: String, subject: String, title: String)

/** Offers the apps a file of the app can be sent with. [title] names the panel on Android. */
expect fun shareFile(uri: String, mimeType: String, title: String)

/** Empties the clipboard, so what was in it does not stay where any app can read it. */
expect fun clearClipboard()

/** Opens the page of this app in the phone's settings. */
expect fun openAppSettings()
