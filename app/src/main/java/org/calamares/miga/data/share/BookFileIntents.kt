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
import kotlinx.coroutines.launch
import org.calamares.miga.data.io.ReadLimits
import org.calamares.miga.data.remote.ShareLink
import org.calamares.miga.data.support.AppDispatchers

/** Android's "open with" (VIEW) and "share to" (SEND) of files, given to the books screen as [BookFiles]. */
object BookFileIntents {

    /** Types other apps give a ".miga" file: a ZIP inside, but often reported as a generic file. */
    private val FILE_TYPES = setOf("application/zip", "application/x-zip-compressed", "application/octet-stream", "application/x-miga")

    private val scope = CoroutineScope(SupervisorJob() + AppDispatchers.io)

    /** Returns true when [intent] carries a file for Miga, which is then copied in the background. */
    fun handle(context: Context, intent: Intent?): Boolean {
        intent ?: return false
        if (intent.action == Intent.ACTION_VIEW) {
            ShareLink.parse(intent.dataString)?.let {
                BookFiles.post(IncomingBookFile.Link(it))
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
            val incoming = try {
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
            BookFiles.post(incoming)
        }
        return true
    }
}
