package org.calamares.miga.data.backup

import kotlinx.datetime.format.char
import kotlinx.datetime.format.DateTimeFormat
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalDate
import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.Flow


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
 * picker, kept as each system does (see [AutoBackupPlatform]: a Storage Access Framework tree with
 * a persisted read/write grant on Android, a bookmark on iPhone); Miga only ever writes its own
 * files there. The password, when [encrypted], is kept apart (see SettingsRepository).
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

/**
 * Whether a backup is owed at [now] (milliseconds), for a system that does not run it on time by
 * itself: none yet, or the last one is as old as the frequency says. After a failure it waits
 * [RETRY_AFTER_MILLIS] instead of trying every time it is asked.
 */
fun AutoBackupConfig.isDue(status: AutoBackupStatus, now: Long): Boolean {
    if (!enabled || folderUri == null) return false
    val failedAt = status.lastErrorAt
    if (status.failing && failedAt != null && now - failedAt in 0 until RETRY_AFTER_MILLIS) return false
    return now >= nextAt(status)
}

/** When the next backup is owed: at once (0) when there is none yet. */
fun AutoBackupConfig.nextAt(status: AutoBackupStatus): Long =
    status.lastSuccessAt?.let { it + frequency.days * DAY_MILLIS } ?: 0L

private const val DAY_MILLIS = 24 * 60 * 60 * 1000L
const val RETRY_AFTER_MILLIS = 60 * 60 * 1000L

/** What each system does for the automatic backup: where it is kept and when it runs. */
interface AutoBackupPlatform {
    /** A backup is being written right now (scheduled or on request). */
    val running: Flow<Boolean>

    /** Said under the switch where the system, not Miga, decides the moment; null where it runs on time. */
    val timingNote: String? get() = null

    /** The name of [folder] (as kept in [AutoBackupConfig.folderUri]), as the system shows it; null when it cannot be known. */
    fun folderName(folder: String): String?

    /**
     * Opens the system's folder picker. [onPicked] gets the folder as it is kept in the settings,
     * with access to it that lasts across restarts, or null when that folder cannot be kept; it is
     * not called when the user picks nothing.
     */
    @Composable
    fun rememberFolderPicker(onPicked: (folder: String?) -> Unit): () -> Unit

    /** [folder] is no longer the one in use. */
    fun release(folder: String) = Unit

    /**
     * Schedules [config] (or cancels it when off). Called when the settings change ([changed]) and
     * when the app starts.
     */
    fun schedule(config: AutoBackupConfig, changed: Boolean = false)

    /** A backup right now (the "Back up now" button), with the same checks. */
    fun runNow()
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
