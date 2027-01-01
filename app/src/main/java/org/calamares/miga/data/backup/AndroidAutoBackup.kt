package org.calamares.miga.data.backup

import android.content.Context
import android.content.Intent
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.core.net.toUri
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.calamares.miga.bestEffort

/**
 * The automatic backup on Android: a folder of the Storage Access Framework, with a grant that
 * lasts, and WorkManager to run [AutoBackupWorker] on time.
 */
class AndroidAutoBackup(private val context: Context) : AutoBackupPlatform {

    override val running: Flow<Boolean>
        get() = runCatching {
            WorkManager.getInstance(context).getWorkInfosByTagFlow(AutoBackupWorker.WORK_TAG).map { infos -> infos.any { it.state == WorkInfo.State.RUNNING } }
        }.getOrElse { flowOf(false) } // interface tests run without WorkManager

    /** As the system shows it; if the folder's app does not answer, its path ("primary:Download/Miga" gives "Download/Miga"). */
    override fun folderName(folder: String): String? {
        val tree = folder.toUri()
        val treeId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull()
        return runCatching {
            val document = DocumentsContract.buildDocumentUriUsingTree(tree, treeId)
            context.contentResolver.query(document, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull() ?: treeId?.substringAfter(':')?.takeIf { it.isNotBlank() }
    }

    @Composable
    override fun rememberFolderPicker(onPicked: (folder: String?) -> Unit): () -> Unit {
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                // Some apps' folders do not allow a grant that lasts across restarts.
                val kept = runCatching { context.contentResolver.takePersistableUriPermission(uri, GRANT) }.isSuccess
                onPicked(uri.toString().takeIf { kept })
            }
        }
        return { picker.launch(null) }
    }

    override fun release(folder: String) {
        bestEffort { context.contentResolver.releasePersistableUriPermission(folder.toUri(), GRANT) }
    }

    override fun schedule(config: AutoBackupConfig, changed: Boolean) = AutoBackupWorker.schedule(context, config, changed)

    override fun runNow() = AutoBackupWorker.runNow(context)

    private companion object {
        const val GRANT = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    }
}
