package org.calamares.miga.data.local

import okio.Sink
import okio.Source
import okio.sink
import okio.source
import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import java.io.File
import org.calamares.miga.bestEffort

/** The application, for shared code that keeps files or preferences. Set by the app as it starts. */
@SuppressLint("StaticFieldLeak") // The application lives as long as the process.
object AppContext {
    lateinit var app: Context
}

/** The addresses are "file://" ones, under the app's internal storage. */
actual object AppFiles {
    actual fun cached(folder: String, name: String): String = "file://" + File(File(AppContext.app.cacheDir, folder), name).absolutePath

    actual fun source(uri: String): Source? = runCatching { AppContext.app.contentResolver.openInputStream(Uri.parse(uri)) }.getOrNull()?.source()

    actual fun sink(uri: String): Sink? = runCatching {
        if (uri.startsWith("file:")) file(uri)?.parentFile?.mkdirs()
        AppContext.app.contentResolver.openOutputStream(Uri.parse(uri))
    }.getOrNull()?.sink()

    actual fun uri(folder: String, name: String): String = "file://" + File(File(AppContext.app.filesDir, folder), name).absolutePath

    actual fun write(uri: String, bytes: ByteArray): Boolean = runCatching {
        val file = file(uri) ?: return false
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
    }.isSuccess

    actual fun read(uri: String): ByteArray? = runCatching { file(uri)?.readBytes() }.getOrNull()

    actual fun size(uri: String): Long =
        if (uri.startsWith("content:")) {
            runCatching { AppContext.app.contentResolver.openAssetFileDescriptor(Uri.parse(uri), "r")?.use { it.length } }.getOrNull()?.coerceAtLeast(0) ?: 0L
        } else {
            file(uri)?.length() ?: 0L
        }

    actual fun delete(uri: String) {
        bestEffort { file(uri)?.delete() }
    }

    private fun file(uri: String): File? = Uri.parse(uri).path?.let(::File)
}
