package org.calamares.miga.data.backup

import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import org.calamares.miga.L10n
import org.calamares.miga.MainActivity
import org.calamares.miga.MigaApp
import org.calamares.miga.R
import org.calamares.miga.android.R as AndroidR
import org.calamares.miga.bestEffort
import org.calamares.miga.data.ai.AiJobs
import org.calamares.miga.data.local.SettingsRepository
import org.calamares.miga.ui.navigation.Destinations

/**
 * Writes the automatic backup into the folder the user chose (Settings > Backup), then deletes
 * the oldest automatic backups beyond the number to keep. Only files named by [AutoBackupFiles]
 * are ever deleted, and only after the new one is written.
 *
 * Runs periodically ([schedule]) with the battery and storage not low, or once on request
 * ([runNow]). A failure is recorded (shown in Settings) and, when notifications are allowed, told
 * in a notification; a temporary one is retried by WorkManager with backoff.
 */
class AutoBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val settings = (applicationContext as MigaApp).settingsRepository
        val config = settings.observeAutoBackupConfig().first()
        // Turned off meanwhile, or a request to run now without a folder: nothing to do.
        if (!config.enabled && !inputData.getBoolean(KEY_NOW, false)) return Result.success()
        val folder = config.folderUri?.toUri() ?: return fail(settings, L10n.str(R.string.auto_backup_error_no_folder), retry = false)
        if (!hasAccess(folder)) return fail(settings, L10n.str(R.string.auto_backup_error_folder_access), retry = false)

        val password = if (config.encrypted) {
            settings.autoBackupPassword() ?: return fail(settings, L10n.str(R.string.auto_backup_error_password), retry = false)
        } else null
        val resolver = applicationContext.contentResolver
        val name = AutoBackupFiles.name(Clock.System.now().toLocalDateTime(TimeZoneContext.System.currentTimeZone()), encrypted = password != null)
        var created: Uri? = null
        return try {
            val parent = DocumentsContract.buildDocumentUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))
            val mime = if (password != null) "application/octet-stream" else "application/zip"
            created = DocumentsContract.createDocument(resolver, parent, mime, name) ?: throw IllegalStateException("The folder did not create the file")
            LibraryBackup.write(applicationContext, created, config.contents, password)
            settings.recordAutoBackupSuccess(name, System.currentTimeMillis())
            deleteOld(folder, config.keep)
            Result.success()
        } catch (e: CancellationException) {
            created?.let { bestEffort { DocumentsContract.deleteDocument(resolver, it) } }
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Automatic backup failed", e)
            // A half-written backup would look like a good one.
            created?.let { bestEffort { DocumentsContract.deleteDocument(resolver, it) } }
            fail(settings, e.message ?: e::class.simpleName.orEmpty(), retry = runAttemptCount < MAX_RETRIES)
        } finally {
            password?.fill('\u0000')
        }
    }

    /** The folder is still shared with Miga (the grant can be revoked, or the folder deleted). */
    private fun hasAccess(folder: Uri): Boolean =
        applicationContext.contentResolver.persistedUriPermissions.any { it.uri == folder && it.isWritePermission }

    /** Deletes the automatic backups beyond [keep] in [folder]; a failure here leaves them. */
    private fun deleteOld(folder: Uri, keep: Int) {
        val resolver = applicationContext.contentResolver
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))
        val files = mutableMapOf<String, String>()
        bestEffort {
            resolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) files[cursor.getString(1)] = cursor.getString(0)
            }
        }
        AutoBackupFiles.toDelete(files.keys.toList(), keep).forEach { old ->
            val id = files.getValue(old)
            runCatching { DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(folder, id)) }
                .onFailure { Log.w(TAG, "Could not delete an old automatic backup", it) }
        }
    }

    private suspend fun fail(settings: SettingsRepository, message: String, retry: Boolean): Result {
        if (retry) return Result.retry()
        settings.recordAutoBackupError(message, System.currentTimeMillis())
        notifyFailure(message)
        return Result.failure()
    }

    private fun notifyFailure(message: String) {
        val context = applicationContext
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, L10n.str(R.string.auto_backup_channel), NotificationManager.IMPORTANCE_DEFAULT)
        )
        val open = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(AiJobs.EXTRA_OPEN_ROUTE, Destinations.settingsSection("backup")),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(AndroidR.drawable.ic_notification_backup)
            .setContentTitle(L10n.str(R.string.auto_backup_failed))
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
    }

    companion object {
        private const val TAG = "AutoBackupWorker"
        private const val PERIODIC_NAME = "miga_auto_backup"
        private const val NOW_NAME = "miga_auto_backup_now"
        /** Tag of both requests, to follow their state in Settings. */
        const val WORK_TAG = "miga_auto_backup"
        private const val KEY_NOW = "now"
        private const val CHANNEL_ID = "auto_backup"
        private const val NOTIFICATION_ID = 7301
        private const val MAX_RETRIES = 3

        private val constraints = Constraints.Builder()
            .setRequiresBatteryNotLow(true)
            .setRequiresStorageNotLow(true)
            .build()

        /**
         * Schedules [config] (or cancels it when off). Called when the settings change and when
         * the app starts, so a restored or updated install keeps its schedule; an unchanged
         * schedule keeps its next run.
         */
        fun schedule(context: Context, config: AutoBackupConfig, changed: Boolean = false) {
            val work = WorkManager.getInstance(context)
            if (!config.enabled || config.folderUri == null) {
                work.cancelUniqueWork(PERIODIC_NAME)
                return
            }
            val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(config.frequency.days, TimeUnit.DAYS)
                .setConstraints(constraints)
                .addTag(WORK_TAG)
                .build()
            work.enqueueUniquePeriodicWork(PERIODIC_NAME, if (changed) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP, request)
        }

        /** A backup right now (the "Back up now" button), with the same checks. */
        fun runNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<AutoBackupWorker>()
                .setInputData(workDataOf(KEY_NOW to true))
                .addTag(WORK_TAG)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NOW_NAME, ExistingWorkPolicy.KEEP, request)
        }
    }
}
