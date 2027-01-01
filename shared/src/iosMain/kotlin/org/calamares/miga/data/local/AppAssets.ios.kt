package org.calamares.miga.data.local

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSBundle
import platform.Foundation.NSFileManager
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.stringWithContentsOfFile

/**
 * The build of ios/ puts them inside the app: in content/app the texts and icons it writes, in
 * content/assets the files the Android app has too.
 */
@OptIn(ExperimentalForeignApi::class)
actual object AppAssets {
    private fun path(name: String): String {
        val content = "${NSBundle.mainBundle.resourcePath}/content"
        return "$content/app/$name".takeIf(NSFileManager.defaultManager::fileExistsAtPath) ?: "$content/assets/$name"
    }

    actual fun read(path: String): String? = NSString.stringWithContentsOfFile(path(path), NSUTF8StringEncoding, null)

    actual fun list(folder: String): List<String> =
        NSFileManager.defaultManager.contentsOfDirectoryAtPath(path(folder), null).orEmpty().map { it.toString() }
}
