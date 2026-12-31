package org.calamares.miga.ui.common

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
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
