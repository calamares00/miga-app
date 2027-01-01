@file:OptIn(ExperimentalForeignApi::class)

package org.calamares.miga

import kotlin.time.Clock
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.calamares.miga.data.backup.IosAutoBackup
import org.calamares.miga.data.backup.nextAt
import org.calamares.miga.data.support.AppDispatchers
import org.calamares.miga.data.sync.SyncEngine
import platform.BackgroundTasks.BGAppRefreshTaskRequest
import platform.BackgroundTasks.BGProcessingTaskRequest
import platform.BackgroundTasks.BGTask
import platform.BackgroundTasks.BGTaskRequest
import platform.BackgroundTasks.BGTaskScheduler
import platform.Foundation.NSDate
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.dateWithTimeIntervalSinceNow

/**
 * What Miga does with the app closed, when the system gives it a turn: the automatic backup and
 * bringing in what other devices changed on the sync servers (WorkManager does both on Android).
 * iOS decides when, from how the app is used, and may never do it: both also happen as the app
 * opens. The two names are in BGTaskSchedulerPermittedIdentifiers (Info.plist).
 */
object BackgroundWork {
    private const val BACKUP = "org.calamares.miga.backup"
    private const val SYNC = "org.calamares.miga.sync"
    private const val SYNC_EVERY_SECONDS = 15 * 60.0

    private val scope = CoroutineScope(SupervisorJob() + AppDispatchers.io)

    /** To be called before the app finishes starting: the system refuses it later. */
    fun register() {
        val scheduler = BGTaskScheduler.sharedScheduler
        scheduler.registerForTaskWithIdentifier(BACKUP, usingQueue = null) { task ->
            run(task) { IosAutoBackup.runIfDue().also { scheduleBackup() } }
        }
        scheduler.registerForTaskWithIdentifier(SYNC, usingQueue = null) { task ->
            run(task) {
                // The next turn is asked for first: this one may be cut short.
                scheduleSync()
                syncAll()
                true
            }
        }
    }

    /** Asks for the next turns; called as the app goes to the background. */
    fun schedule() {
        scope.launch {
            scheduleSync()
            scheduleBackup()
        }
    }

    /** The backup's turn, no sooner than when the next one is owed; none when it is off. */
    suspend fun scheduleBackup() {
        val settings = appServices.settingsRepository
        val config = settings.observeAutoBackupConfig().first()
        if (!config.enabled || config.folderUri == null) {
            BGTaskScheduler.sharedScheduler.cancelTaskRequestWithIdentifier(BACKUP)
            return
        }
        val next = maxOf(config.nextAt(settings.observeAutoBackupStatus().first()), Clock.System.now().toEpochMilliseconds())
        submit(BGProcessingTaskRequest(BACKUP).apply { earliestBeginDate = NSDate.dateWithTimeIntervalSince1970(next / 1000.0) })
    }

    private suspend fun scheduleSync() {
        // With no server there is nothing to bring.
        if (appServices.repository.sync.observeSyncConnections().first().isEmpty()) {
            BGTaskScheduler.sharedScheduler.cancelTaskRequestWithIdentifier(SYNC)
            return
        }
        submit(BGAppRefreshTaskRequest(SYNC).apply { earliestBeginDate = NSDate.dateWithTimeIntervalSinceNow(SYNC_EVERY_SECONDS) })
    }

    private suspend fun syncAll() {
        val repository = appServices.repository
        val engine = SyncEngine(repository)
        repository.sync.observeSyncConnections().first().forEach { engine.syncConnection(it.id) }
    }

    /** Refused in the simulator and when the user turned off background refresh: then there is only what happens as the app opens. */
    private fun submit(request: BGTaskRequest) {
        BGTaskScheduler.sharedScheduler.submitTaskRequest(request, null)
    }

    /** Does [work] in the turn the system gives and says how it went; when the turn runs out, it is cancelled. */
    private fun run(task: BGTask?, work: suspend () -> Boolean) {
        if (task == null) return
        var fine = false
        val job = scope.launch { fine = work() }
        task.expirationHandler = { job.cancel() }
        job.invokeOnCompletion { task.setTaskCompletedWithSuccess(fine) }
    }
}
