package org.calamares.miga.ui.settings

import androidx.compose.ui.text.style.TextOverflow
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.calamares.miga.L10n
import org.calamares.miga.MigaApp
import org.calamares.miga.R
import org.calamares.miga.bestEffort
import org.calamares.miga.data.backup.AutoBackupConfig
import org.calamares.miga.data.backup.AutoBackupStatus
import org.calamares.miga.data.backup.AutoBackupWorker
import org.calamares.miga.data.backup.BackupContents
import org.calamares.miga.data.backup.BackupFrequency
import org.calamares.miga.data.export.BackupCrypto
import org.calamares.miga.ui.components.SecretField

/** Settings > Backup > Automatic backup: what it saves, where, how often, and how it went. */
class AutoBackupViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as MigaApp
    private val settings = app.settingsRepository

    val config: StateFlow<AutoBackupConfig?> = settings.observeAutoBackupConfig()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val status: StateFlow<AutoBackupStatus> = settings.observeAutoBackupStatus()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AutoBackupStatus())

    /** A backup is being written right now (scheduled or on request). */
    val running: StateFlow<Boolean> = workStates()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private fun workStates(): Flow<Boolean> = runCatching {
        WorkManager.getInstance(app).getWorkInfosByTagFlow(AutoBackupWorker.WORK_TAG).map { infos -> infos.any { it.state == WorkInfo.State.RUNNING } }
    }.getOrElse { flowOf(false) } // interface tests run without WorkManager

    /**
     * The chosen folder's name, as the system shows it; if the folder's app does not answer, its
     * path ("primary:Download/Miga" gives "Download/Miga").
     */
    fun folderName(uri: String): String {
        val tree = uri.toUri()
        val treeId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull()
        return runCatching {
            val document = DocumentsContract.buildDocumentUriUsingTree(tree, treeId)
            app.contentResolver.query(document, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
            ?: treeId?.substringAfter(':')?.takeIf { it.isNotBlank() }
            ?: L10n.str(R.string.auto_backup_folder_unknown)
    }

    private fun update(transform: (AutoBackupConfig) -> AutoBackupConfig) {
        viewModelScope.launch {
            val updated = transform(settings.observeAutoBackupConfig().first())
            settings.setAutoBackupConfig(updated)
            AutoBackupWorker.schedule(app, updated, changed = true)
        }
    }

    /**
     * Turns it on with the folder the user picked, keeping the grant across restarts; false when
     * that folder cannot be kept (some apps' folders do not allow it).
     */
    fun chooseFolder(uri: Uri): Boolean {
        val resolver = app.contentResolver
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        if (runCatching { resolver.takePersistableUriPermission(uri, flags) }.isFailure) return false
        val previous = config.value?.folderUri
        // Only the folder in use stays shared with Miga.
        if (previous != null && previous != uri.toString()) {
            bestEffort { resolver.releasePersistableUriPermission(previous.toUri(), flags) }
        }
        update { it.copy(folderUri = uri.toString(), enabled = true) }
        return true
    }

    fun setEnabled(enabled: Boolean) = update { it.copy(enabled = enabled) }
    fun setFrequency(frequency: BackupFrequency) = update { it.copy(frequency = frequency) }
    fun setKeep(keep: Int) = update { it.copy(keep = keep) }
    fun setContents(contents: BackupContents) = update { it.copy(contents = contents) }

    /** Sets or removes the password; [onDone] gets false when the phone could not keep it safely. */
    fun setPassword(password: CharArray?, onDone: (Boolean) -> Unit) {
        viewModelScope.launch { onDone(settings.setAutoBackupPassword(password)) }
    }

    fun runNow() = AutoBackupWorker.runNow(app)
}

/** The automatic backup's options, under the manual backup in Settings > Backup. */
@Composable
fun AutoBackupSettings(onMessage: (String) -> Unit, viewModel: AutoBackupViewModel = viewModel()) {
    val config = viewModel.config.collectAsStateWithLifecycle().value ?: return
    val status by viewModel.status.collectAsStateWithLifecycle()
    val running by viewModel.running.collectAsStateWithLifecycle()
    var askPassword by rememberSaveable { mutableStateOf(false) }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null && !viewModel.chooseFolder(uri)) onMessage(L10n.str(R.string.auto_backup_folder_not_allowed))
    }

    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(L10n.str(R.string.auto_backup), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        SwitchRow(L10n.str(R.string.auto_backup_switch), L10n.str(R.string.auto_backup_switch_desc), config.enabled) { on ->
            // The first time it needs a folder: picking one turns it on.
            if (on && config.folderUri == null) folderPicker.launch(null) else viewModel.setEnabled(on)
        }
        if (!config.enabled) return@Column

        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(L10n.str(R.string.auto_backup_folder), style = MaterialTheme.typography.bodyLarge)
                Text(
                    config.folderUri?.let { viewModel.folderName(it) } ?: L10n.str(R.string.auto_backup_folder_unknown),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = { folderPicker.launch(null) }) { Text(L10n.str(R.string.auto_backup_change)) }
        }

        Choice(
            L10n.str(R.string.auto_backup_frequency),
            listOf(BackupFrequency.DAILY to R.string.auto_backup_daily, BackupFrequency.WEEKLY to R.string.auto_backup_weekly, BackupFrequency.MONTHLY to R.string.auto_backup_monthly)
                .map { (value, label) -> value to L10n.str(label) },
            config.frequency,
            viewModel::setFrequency
        )
        Choice(
            L10n.str(R.string.auto_backup_keep),
            AutoBackupConfig.KEEP_CHOICES.map { it to it.toString() },
            config.keep,
            viewModel::setKeep
        )
        Text(L10n.str(R.string.auto_backup_keep_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        Text(L10n.str(R.string.backup_include), style = MaterialTheme.typography.titleSmall)
        SwitchRow(L10n.str(R.string.backup_include_server_books), L10n.str(R.string.backup_include_server_books_explanation), config.contents.serverBooks) {
            viewModel.setContents(config.contents.copy(serverBooks = it))
        }
        SwitchRow(L10n.str(R.string.backup_include_packs), L10n.str(R.string.backup_include_packs_explanation), config.contents.packs) {
            viewModel.setContents(config.contents.copy(packs = it))
        }
        SwitchRow(L10n.str(R.string.backup_include_settings), L10n.str(R.string.backup_include_settings_explanation), config.contents.settings) {
            viewModel.setContents(config.contents.copy(settings = it))
        }
        SwitchRow(L10n.str(R.string.backup_protect_with_password), L10n.str(R.string.auto_backup_password_desc), config.encrypted) { on ->
            if (on) askPassword = true else viewModel.setPassword(null) {}
        }

        BackupStatus(status)
        FilledTonalButton(onClick = viewModel::runNow, enabled = !running) {
            if (running) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(L10n.str(R.string.auto_backup_running))
            } else {
                Text(L10n.str(R.string.auto_backup_now))
            }
        }
    }

    if (askPassword) {
        AutoBackupPasswordDialog(
            onConfirm = { password ->
                askPassword = false
                viewModel.setPassword(password) { saved -> if (!saved) onMessage(L10n.str(R.string.auto_backup_password_not_saved)) }
            },
            onDismiss = { askPassword = false }
        )
    }
}

/** When the last backup was made, or why the last one failed. */
@Composable
private fun BackupStatus(status: AutoBackupStatus) {
    val lastSuccessAt = status.lastSuccessAt
    val (icon, text, color) = when {
        status.failing -> Triple(
            Icons.Filled.ErrorOutline,
            L10n.str(R.string.auto_backup_last_error_x, status.lastError.orEmpty()),
            MaterialTheme.colorScheme.error
        )
        lastSuccessAt != null -> Triple(
            Icons.Filled.CheckCircle,
            L10n.str(R.string.auto_backup_last_x, DateUtils.getRelativeTimeSpanString(lastSuccessAt).toString()),
            MaterialTheme.colorScheme.onSurfaceVariant
        )
        else -> Triple(Icons.Filled.CheckCircle, L10n.str(R.string.auto_backup_never), MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = color, modifier = Modifier.padding(start = 8.dp))
    }
}

/** A switch with its title and explanation, as one control for TalkBack. */
@Composable
private fun SwitchRow(title: String, explanation: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun <T> Choice(title: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(bottom = 6.dp))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, (value, label) ->
                SegmentedButton(selected = value == selected, onClick = { onSelect(value) }, shape = SegmentedButtonDefaults.itemShape(index, options.size)) {
                    Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/**
 * The automatic backup's password, typed twice. Unlike a manual backup's, Miga keeps it (encrypted
 * on this phone) so it can back up on its own; the user still needs it to restore elsewhere.
 */
@Composable
private fun AutoBackupPasswordDialog(onConfirm: (CharArray) -> Unit, onDismiss: () -> Unit) {
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    val tooShort = password.length < BackupCrypto.MIN_PASSWORD_LENGTH
    val mismatch = repeat.isNotEmpty() && repeat != password
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(L10n.str(R.string.backup_protect_with_password)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SecretField(
                    value = password,
                    onValueChange = { password = it },
                    label = L10n.str(R.string.backup_password),
                    supporting = if (tooShort) L10n.plural(R.plurals.backup_password_min_x, BackupCrypto.MIN_PASSWORD_LENGTH) else null,
                    imeAction = ImeAction.Next
                )
                SecretField(
                    value = repeat,
                    onValueChange = { repeat = it },
                    label = L10n.str(R.string.backup_password_repeat),
                    isError = mismatch,
                    supporting = if (mismatch) L10n.str(R.string.backup_passwords_dont_match) else null
                )
                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp)) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                        Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(L10n.str(R.string.auto_backup_password_warning), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(password.toCharArray()) }, enabled = !tooShort && repeat == password) { Text(L10n.str(R.string.auto_backup_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L10n.str(R.string.cancel)) } }
    )
}
