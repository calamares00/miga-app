package org.calamares.miga.data.backup

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoBackupFilesTest {

    @Test
    fun `names sort by date and say whether they are encrypted`() {
        assertEquals("miga-auto-2026-12-01_030500.zip", AutoBackupFiles.name(LocalDateTime.of(2026, 12, 1, 3, 5), encrypted = false))
        assertEquals("miga-auto-2026-12-01_030500.migabackup", AutoBackupFiles.name(LocalDateTime.of(2026, 12, 1, 3, 5), encrypted = true))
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
}
