@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package org.calamares.miga.data.backup

import androidx.compose.runtime.Composable
import kotlin.io.encoding.Base64
import kotlin.time.Clock
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toLocalDateTime
import org.calamares.miga.BackgroundWork
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.appServices
import org.calamares.miga.data.io.IOException
import org.calamares.miga.data.io.toByteArray
import org.calamares.miga.data.io.toNSData
import org.calamares.miga.data.local.AppFiles
import org.calamares.miga.data.support.AppDispatchers
import org.calamares.miga.ui.common.rememberFolderPicker
import platform.Foundation.NSError
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL

/**
 * The automatic backup on iPhone. The folder is one the user picks in Files (the phone, iCloud
 * Drive or another app's), kept as a bookmark. Nothing runs at a set time here: the backup is made
 * when one is owed as the app opens ([runIfDue]), or in the background when the system gives the
 * app a turn (see [BackgroundWork]), which it may never do.
 */
object IosAutoBackup : AutoBackupPlatform {
    private val scope = CoroutineScope(SupervisorJob() + AppDispatchers.io)
    private val writing = MutableStateFlow(false)
    private val oneAtATime = Mutex()

    override val running: Flow<Boolean> = writing

    override val timingNote: String get() = L10n.str(R.string.auto_backup_ios_note)

    override fun folderName(folder: String): String? = BackupFolder.find(folder)?.lastPathComponent

    @Composable
    override fun rememberFolderPicker(onPicked: (folder: String?) -> Unit): () -> Unit =
        rememberFolderPicker { url: NSURL -> onPicked(BackupFolder.keep(url)) }

    override fun schedule(config: AutoBackupConfig, changed: Boolean) {
        scope.launch { BackgroundWork.scheduleBackup() }
    }

    override fun runNow() {
        scope.launch { run(onRequest = true) }
    }

    /** Makes the backup if one is owed; false only when it was tried and failed. */
    suspend fun runIfDue(): Boolean {
        val settings = appServices.settingsRepository
        val due = settings.observeAutoBackupConfig().first().isDue(settings.observeAutoBackupStatus().first(), Clock.System.now().toEpochMilliseconds())
        return !due || run(onRequest = false)
    }

    /**
     * Writes the backup into the chosen folder and then deletes the oldest automatic ones beyond
     * the number to keep. A failure is recorded, to be shown in the settings.
     */
    private suspend fun run(onRequest: Boolean): Boolean = oneAtATime.withLock {
        val settings = appServices.settingsRepository
        val config = settings.observeAutoBackupConfig().first()
        // Turned off meanwhile.
        if (!config.enabled && !onRequest) return true
        writing.value = true
        var password: CharArray? = null
        try {
            val kept = config.folderUri ?: throw IOException(L10n.str(R.string.auto_backup_error_no_folder))
            val folder = BackupFolder.find(kept) ?: throw IOException(L10n.str(R.string.auto_backup_error_folder_access))
            if (config.encrypted) password = settings.autoBackupPassword() ?: throw IOException(L10n.str(R.string.auto_backup_error_password))
            val name = AutoBackupFiles.name(Clock.System.now().toLocalDateTime(TimeZoneContext.System.currentTimeZone()), encrypted = password != null)
            BackupFolder.add(folder, name, config.keep) { file -> LibraryBackup.write(file, config.contents, password) }
            settings.recordAutoBackupSuccess(name, Clock.System.now().toEpochMilliseconds())
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            settings.recordAutoBackupError(e.message ?: e::class.simpleName.orEmpty(), Clock.System.now().toEpochMilliseconds())
            false
        } finally {
            password?.fill('\u0000')
            writing.value = false
        }
    }
}

/** The folder of the automatic backups: one outside the app, which the system lets it reach while it holds its bookmark. */
internal object BackupFolder {
    private const val SCHEME = "bookmark:"

    /** [url], just picked by the user, as it is kept in the settings; null when the system gives no bookmark for it. */
    fun keep(url: NSURL): String? = reaching(url) {
        url.bookmarkDataWithOptions(0u, includingResourceValuesForKeys = null, relativeToURL = null, error = null)
    }?.let { SCHEME + Base64.encode(it.toByteArray()) }

    /** The folder kept as [folder], wherever it is now; null when it is gone or it is not one of these. */
    fun find(folder: String): NSURL? {
        if (!folder.startsWith(SCHEME)) return null
        val bookmark = runCatching { Base64.decode(folder.removePrefix(SCHEME)) }.getOrNull() ?: return null
        return NSURL.URLByResolvingBookmarkData(bookmark.toNSData(), options = 0u, relativeToURL = null, bookmarkDataIsStale = null, error = null)
    }

    /**
     * Puts in [folder] the file [name] that [write] fills (first in the app's cache: a half-written
     * backup would look like a good one), then deletes the automatic backups beyond the newest
     * [keep]. Only files named by [AutoBackupFiles] are ever deleted, and only after the new one is there.
     */
    suspend fun add(folder: NSURL, name: String, keep: Int, write: suspend (file: String) -> Unit) {
        val written = AppFiles.cached("auto-backup", name)
        try {
            write(written)
            val source = AppFiles.path(written) ?: throw IOException(L10n.str(R.string.couldnt_open_file))
            reaching(folder) {
                val files = NSFileManager.defaultManager
                val target = folder.URLByAppendingPathComponent(name) ?: throw IOException(L10n.str(R.string.auto_backup_error_folder_access))
                memScoped {
                    val error = alloc<ObjCObjectVar<NSError?>>()
                    if (!files.copyItemAtURL(NSURL.fileURLWithPath(source), target, error.ptr)) {
                        files.removeItemAtURL(target, null)
                        throw IOException(error.value?.localizedDescription ?: L10n.str(R.string.auto_backup_error_folder_access))
                    }
                }
                val names = folder.path?.let { files.contentsOfDirectoryAtPath(it, null) }.orEmpty().filterIsInstance<String>()
                // A failure here leaves them.
                AutoBackupFiles.toDelete(names, keep).forEach { old -> folder.URLByAppendingPathComponent(old)?.let { files.removeItemAtURL(it, null) } }
            }
        } finally {
            AppFiles.delete(written)
        }
    }

    /** A folder outside the app is only reached between these two calls. */
    private inline fun <T> reaching(folder: NSURL, work: () -> T): T {
        val opened = folder.startAccessingSecurityScopedResource()
        try {
            return work()
        } finally {
            if (opened) folder.stopAccessingSecurityScopedResource()
        }
    }
}
