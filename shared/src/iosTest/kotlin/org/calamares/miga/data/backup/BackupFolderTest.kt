@file:OptIn(ExperimentalForeignApi::class)

package org.calamares.miga.data.backup

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.runBlocking
import org.calamares.miga.data.io.IOException
import org.calamares.miga.data.io.toByteArray
import org.calamares.miga.data.io.toNSData
import org.calamares.miga.data.local.AppFiles
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.writeToFile

/** The folder of the automatic backups on an iPhone: kept as a bookmark, filled and tidied. */
class BackupFolderTest {
    private val path = NSTemporaryDirectory() + "backups-" + Uuid.random()
    private val files = NSFileManager.defaultManager

    private fun folder(): NSURL {
        assertTrue(files.createDirectoryAtPath(path, withIntermediateDirectories = true, attributes = null, error = null))
        return NSURL.fileURLWithPath(path, isDirectory = true)
    }

    private fun names() = files.contentsOfDirectoryAtPath(path, null).orEmpty().map { it.toString() }.sorted()

    private fun put(name: String) {
        assertTrue("old".encodeToByteArray().toNSData().writeToFile("$path/$name", atomically = true))
    }

    @Test
    fun `a folder is kept as a bookmark and found again`() {
        val kept = assertNotNull(BackupFolder.keep(folder()))
        assertTrue(kept.startsWith("bookmark:"), kept.take(20))
        val found = assertNotNull(BackupFolder.find(kept))
        assertEquals(path.substringAfterLast('/'), found.lastPathComponent)
        assertEquals(path.substringAfterLast('/'), IosAutoBackup.folderName(kept))
        // What Android keeps, or anything else, is no folder here.
        assertNull(BackupFolder.find("content://com.android.externalstorage.documents/tree/primary%3ABackups"))
        assertNull(BackupFolder.find("bookmark:not base64"))
    }

    @Test
    fun `the new backup goes in and only the oldest automatic ones go out`() = runBlocking {
        val folder = folder()
        listOf("miga-auto-2026-11-01_030000.zip", "miga-auto-2026-11-08_030000.migabackup", "miga-auto-2026-11-15_030000.zip", "my own backup.zip", "miga-auto-notes.txt").forEach(::put)
        val name = "miga-auto-2026-11-22_030000.zip"
        BackupFolder.add(folder, name, keep = 3) { file -> assertTrue(AppFiles.write(file, "new".encodeToByteArray())) }
        assertEquals(
            listOf("miga-auto-2026-11-08_030000.migabackup", "miga-auto-2026-11-15_030000.zip", name, "miga-auto-notes.txt", "my own backup.zip").sorted(),
            names()
        )
        assertEquals("new", NSData.dataWithContentsOfFile("$path/$name")?.toByteArray()?.decodeToString())
        // Nothing of it is left in the app's cache.
        assertNull(AppFiles.read(AppFiles.cached("auto-backup", name)))
    }

    @Test
    fun `a backup that cannot be written leaves the folder as it was`() = runBlocking {
        val folder = folder()
        val before = listOf("miga-auto-2026-11-01_030000.zip", "miga-auto-2026-11-08_030000.zip")
        before.forEach(::put)
        assertFailsWith<IOException> {
            BackupFolder.add(folder, "miga-auto-2026-11-22_030000.zip", keep = 1) { throw IOException("no room") }
        }
        assertEquals(before, names())
        // A folder that is gone: the copy fails and nothing is deleted.
        assertFailsWith<IOException> {
            BackupFolder.add(NSURL.fileURLWithPath("$path/gone", isDirectory = true), "miga-auto-2026-11-22_030000.zip", keep = 1) { file ->
                assertTrue(AppFiles.write(file, "new".encodeToByteArray()))
            }
        }
        assertEquals(before, names())
    }
}
