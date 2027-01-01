package org.calamares.miga.ui.common

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import org.calamares.miga.data.local.AppFiles
import platform.Foundation.NSURL
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UniformTypeIdentifiers.UTTypeFolder
import platform.UniformTypeIdentifiers.UTTypeItem
import platform.darwin.NSObject

@Composable
actual fun rememberFileSaver(onDone: (saved: Boolean) -> Unit): (uri: String, name: String, mimeType: String) -> Unit {
    val done by rememberUpdatedState(onDone)
    // The picker does not keep its delegate alive.
    val delegate = remember { PickerDelegate { if (it != null) done(true) } }
    return { uri, _, _ ->
        val path = AppFiles.path(uri)
        val screen = topController()
        if (path == null || screen == null) {
            done(false)
        } else {
            // The system itself makes the copy, with the file's own name.
            val picker = UIDocumentPickerViewController(forExportingURLs = listOf(NSURL.fileURLWithPath(path)), asCopy = true)
            picker.delegate = delegate
            screen.presentViewController(picker, true, null)
        }
    }
}

/** The system only takes files already written: it is prepared in the cache, copied where the user says and deleted. */
@Composable
actual fun rememberNewFile(
    mimeType: String,
    write: suspend (uri: String) -> String?,
    onDone: (error: String?) -> Unit,
    onCancel: () -> Unit
): (name: String) -> Unit {
    val fill by rememberUpdatedState(write)
    val done by rememberUpdatedState(onDone)
    val cancelled by rememberUpdatedState(onCancel)
    val scope = rememberCoroutineScope()
    val written = remember { mutableStateOf<String?>(null) }
    val delegate = remember {
        PickerDelegate { url ->
            written.value?.let(AppFiles::delete)
            if (url != null) done(null) else cancelled()
        }
    }
    return { name ->
        scope.launch {
            val file = AppFiles.cached("exports", name)
            written.value = file
            val error = fill(file)
            val path = AppFiles.path(file)
            if (error != null || path == null) {
                AppFiles.delete(file)
                done(error.orEmpty())
            } else {
                val picker = UIDocumentPickerViewController(forExportingURLs = listOf(NSURL.fileURLWithPath(path)), asCopy = true)
                picker.delegate = delegate
                topController()?.presentViewController(picker, true, null)
            }
        }
    }
}

@Composable
actual fun rememberFilePicker(onPicked: (uri: String) -> Unit): () -> Unit {
    val picked by rememberUpdatedState(onPicked)
    val delegate = remember { PickerDelegate { url -> url?.absoluteString?.let { picked(it) } } }
    return {
        // Any file: a backup that came by mail may not have its own type. The system gives a copy.
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeItem), asCopy = true)
        picker.delegate = delegate
        topController()?.presentViewController(picker, true, null)
    }
}

/** Opens Files to choose a folder, which the app can go on reaching through a bookmark made of what [onPicked] gets. */
@Composable
fun rememberFolderPicker(onPicked: (NSURL) -> Unit): () -> Unit {
    val picked by rememberUpdatedState(onPicked)
    val delegate = remember { PickerDelegate { url -> url?.let { picked(it) } } }
    return {
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeFolder))
        picker.delegate = delegate
        topController()?.presentViewController(picker, true, null)
    }
}

/** [onPicked] gets null when the user closes the picker. */
private class PickerDelegate(private val onPicked: (NSURL?) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = onPicked(null)

    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) =
        onPicked(didPickDocumentsAtURLs.firstOrNull() as? NSURL)
}
