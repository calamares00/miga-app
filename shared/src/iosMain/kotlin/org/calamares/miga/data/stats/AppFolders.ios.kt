package org.calamares.miga.data.stats

import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.SYSTEM
import org.calamares.miga.data.local.AppDatabase
import org.calamares.miga.data.local.AppFiles

/** Everything the app keeps, its database too, is in its documents folder. */
actual object AppFolders {
    private val kept: List<Path> get() = FileSystem.SYSTEM.listOrNull(checkNotNull(photos.parent)).orEmpty()

    actual val photos: Path get() = checkNotNull(AppFiles.path("app:photos")).toPath()
    actual val database: List<Path> get() = kept.filter { it.name.startsWith(AppDatabase.DATABASE_NAME) }
    actual val cache: List<Path> get() = listOf(checkNotNull(AppFiles.path("cache:")).toPath())
    actual val other: List<Path> get() = kept.filter { it != photos } - database.toSet()
}
