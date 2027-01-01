package org.calamares.miga.data.share

import android.content.ContentResolver
import android.content.Context
import org.calamares.miga.data.io.copyTo
import org.calamares.miga.data.io.limitedTo
import org.calamares.miga.data.local.AppFiles
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.calamares.miga.data.io.ReadLimits
import org.calamares.miga.data.remote.ShareLink
import org.calamares.miga.data.support.AppDispatchers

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
 * Mailbox between MainActivity, which receives "open with" (VIEW) and "share to" (SEND) of files,
 * and the books screen, which asks whether to import them. Kept until consumed, like [ShoppingIntents].
 */
object BookFileIntents {

    /** Types other apps give a ".miga" file: a ZIP inside, but often reported as a generic file. */
    private val FILE_TYPES = setOf("application/zip", "application/x-zip-compressed", "application/octet-stream", "application/x-miga")

    private val scope = CoroutineScope(SupervisorJob() + AppDispatchers.io)
    private val _event = MutableStateFlow<IncomingBookFile?>(null)
    val event: StateFlow<IncomingBookFile?> = _event

    /** Returns true when [intent] carries a file for Miga, which is then copied in the background. */
    fun handle(context: Context, intent: Intent?): Boolean {
        intent ?: return false
        if (intent.action == Intent.ACTION_VIEW) {
            ShareLink.parse(intent.dataString)?.let {
                _event.value = IncomingBookFile.Link(it)
                return true
            }
        }
        val uri: Uri = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            else -> null
        } ?: return false
        // Only files: other links (miga://openrouter...) belong to someone else.
        if (uri.scheme != ContentResolver.SCHEME_CONTENT && uri.scheme != ContentResolver.SCHEME_FILE) return false
        val type = intent.type ?: context.contentResolver.getType(uri)
        if (type != null && type !in FILE_TYPES) return false
        val appContext = context.applicationContext
        scope.launch {
            _event.value = try {
                File(appContext.cacheDir, "incoming").listFiles()?.forEach { it.delete() }
                val file = AppFiles.cached("incoming", "${UUID.randomUUID()}.miga")
                // Same bound as a downloaded pack: a book with its photos, never an endless stream.
                AppFiles.source(uri.toString())?.use { input ->
                    AppFiles.sink(file)?.use { input.limitedTo(ReadLimits.SHARED_BOOK_BYTES).copyTo(it) }
                } ?: error("No stream")
                IncomingBookFile.Ready(file)
            } catch (e: Exception) {
                IncomingBookFile.Unreadable
            }
        }
        return true
    }

    fun consume() {
        _event.value = null
    }
}
