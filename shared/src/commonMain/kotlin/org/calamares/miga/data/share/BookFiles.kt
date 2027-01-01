package org.calamares.miga.data.share

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.calamares.miga.data.remote.ShareLink

/**
 * A Miga file opened from another app (a book shared by WhatsApp, Telegram, the mail or the file
 * manager), waiting for the books screen to offer importing it.
 */
sealed interface IncomingBookFile {
    /** Copied to the app's cache: the other app's permission to read it does not last. */
    data class Ready(val file: String) : IncomingBookFile
    data object Unreadable : IncomingBookFile

    /** A book link (miga-share.calamares.org/s/<id>#<key>): downloaded and decrypted by the books screen. */
    data class Link(val link: ShareLink) : IncomingBookFile
}

/**
 * Mailbox between what the app is opened with and the books screen, which asks whether to import
 * it. Kept until consumed, like [ShoppingEvents].
 */
object BookFiles {
    private val _event = MutableStateFlow<IncomingBookFile?>(null)
    val event: StateFlow<IncomingBookFile?> = _event

    fun post(file: IncomingBookFile) {
        _event.value = file
    }

    fun consume() {
        _event.value = null
    }
}
