package org.calamares.miga.data.backup

import kotlinx.datetime.LocalDateTime
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test

class AutoBackupFilesTest {

    @Test
    fun `names sort by date and say whether they are encrypted`() {
        assertEquals("miga-auto-2026-12-01_030500.zip", AutoBackupFiles.name(LocalDateTime(2026, 12, 1, 3, 5), encrypted = false))
        assertEquals("miga-auto-2026-12-01_030500.migabackup", AutoBackupFiles.name(LocalDateTime(2026, 12, 1, 3, 5), encrypted = true))
    }

    @Test
    fun `only the oldest automatic backups beyond the ones to keep are deleted`() {
        val names = listOf(
            "miga-auto-2026-11-01_030000.zip",
            "miga-auto-2026-11-08_030000.migabackup",
            "miga-auto-2026-11-15_030000.zip",
            "miga-auto-2026-11-22_030000.zip",
            "miga_copia_2026-10-01.zip",
            "miga-auto-notes.txt",
            "fotos.zip"
        )
        assertEquals(listOf("miga-auto-2026-11-08_030000.migabackup", "miga-auto-2026-11-01_030000.zip"), AutoBackupFiles.toDelete(names, keep = 2))
        assertEquals(emptyList<String>(), AutoBackupFiles.toDelete(names, keep = 5))
    }

    @Test
    fun `at least one backup is always kept`() {
        assertEquals(listOf("miga-auto-2026-11-01_030000.zip"), AutoBackupFiles.toDelete(listOf("miga-auto-2026-11-01_030000.zip", "miga-auto-2026-11-02_030000.zip"), keep = 0))
    }

    @Test
    fun `files of the user are never taken for automatic backups`() {
        assertFalse(AutoBackupFiles.isAutomatic("miga-auto-2026-11-01_030000.zip.bak"))
        assertFalse(AutoBackupFiles.isAutomatic("mi-copia-miga-auto-2026-11-01_030000.zip"))
        assertTrue(AutoBackupFiles.isAutomatic("miga-auto-2026-11-01_030000.zip"))
    }

    @Test
    fun `a failure after the last success shows`() {
        assertTrue(AutoBackupStatus(lastSuccessAt = 10, lastErrorAt = 20, lastError = "x").failing)
        assertFalse(AutoBackupStatus(lastSuccessAt = 30, lastErrorAt = 20, lastError = "x").failing)
    }

    @Test
    fun `a backup is owed when there is none or the last one is old enough`() {
        val day = 24 * 60 * 60 * 1000L
        val weekly = AutoBackupConfig(enabled = true, frequency = BackupFrequency.WEEKLY, folderUri = "folder")
        assertTrue(weekly.isDue(AutoBackupStatus(), now = 50 * day))
        assertFalse(weekly.isDue(AutoBackupStatus(lastSuccessAt = 44 * day), now = 50 * day))
        assertTrue(weekly.isDue(AutoBackupStatus(lastSuccessAt = 43 * day), now = 50 * day))
        assertEquals(51 * day, weekly.nextAt(AutoBackupStatus(lastSuccessAt = 44 * day)))
        assertTrue(weekly.copy(frequency = BackupFrequency.DAILY).isDue(AutoBackupStatus(lastSuccessAt = 49 * day), now = 50 * day))
        // Off, or with no folder: never.
        assertFalse(weekly.copy(enabled = false).isDue(AutoBackupStatus(), now = 50 * day))
        assertFalse(weekly.copy(folderUri = null).isDue(AutoBackupStatus(), now = 50 * day))
    }

    @Test
    fun `after a failure it waits before trying again`() {
        val day = 24 * 60 * 60 * 1000L
        val daily = AutoBackupConfig(enabled = true, frequency = BackupFrequency.DAILY, folderUri = "folder")
        val failed = AutoBackupStatus(lastSuccessAt = 40 * day, lastErrorAt = 50 * day, lastError = "x")
        assertFalse(daily.isDue(failed, now = 50 * day + 10 * 60 * 1000L))
        assertTrue(daily.isDue(failed, now = 50 * day + RETRY_AFTER_MILLIS))
        // A failure older than the last success does not count.
        assertTrue(daily.isDue(AutoBackupStatus(lastSuccessAt = 49 * day, lastErrorAt = 48 * day, lastError = "x"), now = 50 * day))
    }
}
