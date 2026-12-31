package org.calamares.miga.data.local

import java.io.IOException

actual object AppAssets {
    actual fun read(path: String): String? = try {
        AppContext.app.assets.open(path).bufferedReader().use { it.readText() }
    } catch (e: IOException) {
        null
    }

    actual fun list(folder: String): List<String> = try {
        AppContext.app.assets.list(folder)?.toList().orEmpty()
    } catch (e: IOException) {
        emptyList()
    }
}
