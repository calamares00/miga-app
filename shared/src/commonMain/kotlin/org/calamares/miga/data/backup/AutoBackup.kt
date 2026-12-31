package org.calamares.miga.data.backup

import kotlinx.datetime.format.char
import kotlinx.datetime.format.DateTimeFormat
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalDate


/** What a full backup includes besides the user's own books. All on by default. */
data class BackupContents(
    val serverBooks: Boolean = true,
    val packs: Boolean = true,
    val settings: Boolean = true
)

/** How often the automatic backup runs. */
enum class BackupFrequency(val key: String, val days: Long) {
    DAILY("daily", 1), WEEKLY("weekly", 7), MONTHLY("monthly", 30);

    companion object {
        fun fromKey(key: String?) = entries.firstOrNull { it.key == key } ?: WEEKLY
    }
}

/**
 * Settings > Backup > Automatic backup. [folderUri] is a folder the user picked through the system
 * picker (Storage Access Framework), with a persisted read/write grant; Miga only ever writes its
 * own files there. The password, when [encrypted], is kept apart (see SettingsRepository).
 */
data class AutoBackupConfig(
    val enabled: Boolean = false,
    val frequency: BackupFrequency = BackupFrequency.WEEKLY,
    val folderUri: String? = null,
    /** How many automatic backups to keep; older ones are deleted after a new one is written. */
    val keep: Int = DEFAULT_KEEP,
    val contents: BackupContents = BackupContents(),
    val encrypted: Boolean = false
) {
    companion object {
        const val DEFAULT_KEEP = 5
        val KEEP_CHOICES = listOf(3, 5, 10)
    }
}

/** The outcome of the last automatic backup. */
data class AutoBackupStatus(
    val lastSuccessAt: Long? = null,
    val lastFile: String? = null,
    val lastErrorAt: Long? = null,
    val lastError: String? = null
) {
    /** The last run failed (after the last success). */
    val failing: Boolean get() = lastErrorAt != null && (lastSuccessAt == null || lastErrorAt > lastSuccessAt)
}

/** File names of the automatic backups. Pure, so it can be unit tested. */
object AutoBackupFiles {

    /** Every automatic backup starts with it; only those are ever deleted. */
    const val PREFIX = "miga-auto-"
    const val ZIP = ".zip"
    const val ENCRYPTED = ".migabackup"
    private val STAMP: DateTimeFormat<LocalDateTime> = LocalDateTime.Format { date(LocalDate.Formats.ISO); char('_'); hour(); minute(); second() }
    private val NAME = Regex("""^$PREFIX\d{4}-\d{2}-\d{2}_\d{6}(?:\.zip|\.migabackup)$""")

    /** "miga-auto-2026-12-01_030000.zip": sortable by name, so the newest is last. */
    fun name(at: LocalDateTime, encrypted: Boolean): String = PREFIX + STAMP.format(at) + if (encrypted) ENCRYPTED else ZIP

    fun isAutomatic(name: String): Boolean = NAME.matches(name)

    /** The automatic backups among [names] beyond the newest [keep]; anything else is never touched. */
    fun toDelete(names: List<String>, keep: Int): List<String> =
        names.filter(::isAutomatic).sortedDescending().drop(keep.coerceAtLeast(1))
}
