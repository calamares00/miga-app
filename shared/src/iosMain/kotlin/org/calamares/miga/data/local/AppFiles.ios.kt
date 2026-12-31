package org.calamares.miga.data.local

import kotlinx.cinterop.ExperimentalForeignApi
import org.calamares.miga.data.io.toByteArray
import org.calamares.miga.data.io.toNSData
import platform.Foundation.NSData
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSNumber
import platform.Foundation.NSSearchPathForDirectoriesInDomains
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
    private val documents: String get() = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true).first().toString()

    /** Where the file is now, to open it; null when [uri] is not one of these. */
    fun path(uri: String): String? = if (uri.startsWith(SCHEME)) documents + "/" + uri.removePrefix(SCHEME) else null

    actual fun uri(folder: String, name: String): String = "$SCHEME$folder/$name"

    actual fun write(uri: String, bytes: ByteArray): Boolean {
        val path = path(uri) ?: return false
        NSFileManager.defaultManager.createDirectoryAtPath(path.substringBeforeLast('/'), withIntermediateDirectories = true, attributes = null, error = null)
        return bytes.toNSData().writeToFile(path, atomically = true)
    }

    actual fun read(uri: String): ByteArray? = path(uri)?.let { NSData.dataWithContentsOfFile(it) }?.toByteArray()

    actual fun size(uri: String): Long =
        path(uri)?.let { NSFileManager.defaultManager.attributesOfItemAtPath(it, null) }?.get(NSFileSize)?.let { (it as NSNumber).longLongValue } ?: 0L

    actual fun delete(uri: String) {
        path(uri)?.let { NSFileManager.defaultManager.removeItemAtPath(it, null) }
    }
}
