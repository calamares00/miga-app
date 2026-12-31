package org.calamares.miga.data.local

import kotlinx.cinterop.ExperimentalForeignApi
import org.calamares.miga.data.io.toByteArray
import org.calamares.miga.data.io.toNSData
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.SYSTEM
import okio.Sink
import okio.Source
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSData
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSNumber
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSSearchPathDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.writeToFile

/**
 * The addresses are "app:photos/x.jpg": iOS moves the app's folder with every update, so a whole
 * path would stop being true.
 */
@OptIn(ExperimentalForeignApi::class)
actual object AppFiles {
    private const val SCHEME = "app:"
    private const val CACHE_SCHEME = "cache:"
    private val documents: String get() = folder(NSDocumentDirectory)

    private fun folder(id: NSSearchPathDirectory): String = NSSearchPathForDirectoriesInDomains(id, NSUserDomainMask, true).first().toString()

    /** Where the file is now, to open it: one of these, or one the user picked ("file:"). Null for any other address. */
    fun path(uri: String): String? = when {
        uri.startsWith(SCHEME) -> documents + "/" + uri.removePrefix(SCHEME)
        uri.startsWith(CACHE_SCHEME) -> folder(NSCachesDirectory) + "/" + uri.removePrefix(CACHE_SCHEME)
        uri.startsWith("file:") -> NSURL.URLWithString(uri)?.path
        else -> null
    }

    actual fun uri(folder: String, name: String): String = "$SCHEME$folder/$name"

    actual fun cached(folder: String, name: String): String = "$CACHE_SCHEME$folder/$name"

    actual fun source(uri: String): Source? = path(uri)?.let { runCatching { FileSystem.SYSTEM.source(it.toPath()) }.getOrNull() }

    actual fun sink(uri: String): Sink? = path(uri)?.let {
        createFolder(it)
        runCatching { FileSystem.SYSTEM.sink(it.toPath()) }.getOrNull()
    }

    private fun createFolder(path: String) {
        NSFileManager.defaultManager.createDirectoryAtPath(path.substringBeforeLast('/'), withIntermediateDirectories = true, attributes = null, error = null)
    }

    actual fun write(uri: String, bytes: ByteArray): Boolean {
        val path = path(uri) ?: return false
        createFolder(path)
        return bytes.toNSData().writeToFile(path, atomically = true)
    }

    actual fun read(uri: String): ByteArray? = path(uri)?.let { NSData.dataWithContentsOfFile(it) }?.toByteArray()

    actual fun size(uri: String): Long =
        path(uri)?.let { NSFileManager.defaultManager.attributesOfItemAtPath(it, null) }?.get(NSFileSize)?.let { (it as NSNumber).longLongValue } ?: 0L

    actual fun delete(uri: String) {
        path(uri)?.let { NSFileManager.defaultManager.removeItemAtPath(it, null) }
    }
}
