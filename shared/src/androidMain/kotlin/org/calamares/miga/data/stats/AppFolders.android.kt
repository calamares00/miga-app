package org.calamares.miga.data.stats

import java.io.File
import okio.Path
import okio.Path.Companion.toOkioPath
import org.calamares.miga.data.local.AppContext
import org.calamares.miga.data.local.AppDatabase

actual object AppFolders {
    private val app get() = AppContext.app

    actual val photos: Path get() = File(app.filesDir, "photos").toOkioPath()
    actual val database: List<Path> get() = listOfNotNull(app.getDatabasePath(AppDatabase.DATABASE_NAME).parentFile?.toOkioPath())
    actual val cache: List<Path> get() = listOfNotNull(app.cacheDir, app.externalCacheDir).map { it.toOkioPath() }
    actual val other: List<Path>
        get() = (app.filesDir.listFiles().orEmpty().filter { it.name != "photos" } + File(app.applicationInfo.dataDir, "shared_prefs")).map { it.toOkioPath() }
}
