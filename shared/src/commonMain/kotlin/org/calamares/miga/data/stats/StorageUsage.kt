package org.calamares.miga.data.stats

import okio.FileSystem
import okio.Path
import okio.SYSTEM
import org.calamares.miga.bestEffort

/**
 * How much space the app takes on the device, by kind: recipe and cover photos (and how many of
 * them are no longer used), the database, the cache and the rest of the app's files.
 */
data class StorageUsage(
    val photosBytes: Long,
    val photosCount: Int,
    val unusedPhotosBytes: Long,
    val unusedPhotosCount: Int,
    val databaseBytes: Long,
    val cacheBytes: Long,
    val otherBytes: Long
) {
    val totalBytes: Long get() = photosBytes + databaseBytes + cacheBytes + otherBytes
}

/** Where the app's files are. */
expect object AppFolders {
    val photos: Path

    /** Files and folders of the database. */
    val database: List<Path>

    /** What is there only to save time, that the system can delete too. */
    val cache: List<Path>

    /** The rest of what the app keeps: settings and other files. */
    val other: List<Path>
}

/** A stored photo file, as needed to decide whether it is still used. */
data class PhotoFileInfo(val name: String, val bytes: Long, val lastModified: Long)

object StorageUsageScanner {

    /**
     * Photos newer than this are never considered unused: one may have just been taken for a recipe
     * that is still being edited and not saved yet.
     */
    const val UNUSED_PHOTO_MIN_AGE_MILLIS = 24L * 60 * 60 * 1000

    /** File names of the photos referenced by [uris] (the addresses of AppFiles). */
    fun referencedNames(uris: Collection<String?>): Set<String> =
        uris.mapNotNull { uri ->
            uri?.takeIf { it.startsWith("file:") || it.startsWith("app:") }?.substringBefore('?')?.substringAfterLast('/')?.takeIf { it.isNotEmpty() }
        }.toSet()

    /** The [photos] no recipe or book cover uses ([referenced] file names) and older than a day. */
    fun unusedPhotos(photos: List<PhotoFileInfo>, referenced: Set<String>, now: Long): List<PhotoFileInfo> =
        photos.filter { it.name !in referenced && now - it.lastModified >= UNUSED_PHOTO_MIN_AGE_MILLIS }

    private val files = FileSystem.SYSTEM

    private fun photoFiles(): List<PhotoFileInfo> = files.listOrNull(AppFolders.photos).orEmpty().mapNotNull { path ->
        val info = files.metadataOrNull(path)?.takeIf { it.isRegularFile } ?: return@mapNotNull null
        PhotoFileInfo(path.name, info.size ?: 0L, info.lastModifiedAtMillis ?: 0L)
    }

    fun scan(referencedNames: Set<String>, now: Long): StorageUsage {
        val photos = photoFiles()
        val unused = unusedPhotos(photos, referencedNames, now)
        val photosBytes = photos.sumOf { it.bytes }
        return StorageUsage(
            photosBytes = photosBytes,
            photosCount = photos.size,
            unusedPhotosBytes = unused.sumOf { it.bytes },
            unusedPhotosCount = unused.size,
            databaseBytes = AppFolders.database.sumOf(::sizeOf),
            cacheBytes = AppFolders.cache.sumOf(::sizeOf),
            otherBytes = AppFolders.other.sumOf(::sizeOf)
        )
    }

    /** Deletes the unused photos (see [unusedPhotos]) and returns how many were deleted. */
    fun deleteUnusedPhotos(referencedNames: Set<String>, now: Long): Int {
        val unused = unusedPhotos(photoFiles(), referencedNames, now)
        return unused.count { runCatching { files.delete(AppFolders.photos / it.name) }.isSuccess }
    }

    /**
     * Empties the cache except [keep] (the image loader's own cache, which is cleared through the
     * loader so it does not end up out of step with its files).
     */
    fun clearCache(keep: Set<String>) {
        AppFolders.cache.flatMap { files.listOrNull(it).orEmpty() }.filter { it.name !in keep }
            .forEach { bestEffort { files.deleteRecursively(it) } }
    }

    private fun sizeOf(path: Path): Long {
        val info = files.metadataOrNull(path) ?: return 0L
        return if (info.isRegularFile) info.size ?: 0L else files.listOrNull(path).orEmpty().sumOf(::sizeOf)
    }
}
