package org.calamares.miga.ui.common

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.use
import org.calamares.miga.data.io.copyTo
import org.calamares.miga.data.local.AppFiles
import org.calamares.miga.data.support.AppDispatchers

@Composable
actual fun rememberFileSaver(onDone: (saved: Boolean) -> Unit): (uri: String, name: String, mimeType: String) -> Unit {
    val scope = rememberCoroutineScope()
    // Kept if Android closes the app while the user chooses the folder.
    var source by rememberSaveable { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(remember { CreateFile() }) { destination ->
        val from = source
        if (destination != null && from != null) scope.launch { onDone(withContext(AppDispatchers.io) { copy(from, destination.toString()) }) }
    }
    return { uri, name, mimeType ->
        source = uri
        launcher.launch(name to mimeType)
    }
}

@Composable
actual fun rememberNewFile(
    mimeType: String,
    write: suspend (uri: String) -> String?,
    onDone: (error: String?) -> Unit,
    onCancel: () -> Unit
): (name: String) -> Unit {
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mimeType)) { uri ->
        if (uri == null) onCancel() else scope.launch { onDone(write(uri.toString())) }
    }
    return { name -> launcher.launch(name) }
}

@Composable
actual fun rememberFilePicker(onPicked: (uri: String) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { onPicked(it.toString()) } }
    return { launcher.launch(BACKUP_MIME_TYPES) }
}

@Composable
actual fun rememberPhotoPicker(onPicked: (uri: String) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> uri?.let { onPicked(it.toString()) } }
    return { launcher.launch("image/*") }
}

@Composable
actual fun rememberPhotosPicker(max: Int, onPicked: (uris: List<String>) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(maxItems = max)) { uris ->
        if (uris.isNotEmpty()) onPicked(uris.map { it.toString() })
    }
    return { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}

private fun copy(from: String, to: String): Boolean = runCatching {
    val source = AppFiles.source(from) ?: return false
    source.use { read -> AppFiles.sink(to)?.use { read.copyTo(it) } ?: return false }
}.isSuccess

/** CreateDocument, but with the type in each call: the system's picker needs the real one of the new file. */
private class CreateFile : ActivityResultContract<Pair<String, String>, Uri?>() {
    override fun createIntent(context: Context, input: Pair<String, String>): Intent =
        ActivityResultContracts.CreateDocument(input.second).createIntent(context, input.first)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        ActivityResultContracts.CreateDocument("*/*").parseResult(resultCode, intent)
}
