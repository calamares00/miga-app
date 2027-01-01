package org.calamares.miga.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import org.calamares.miga.data.local.AppFiles
import platform.Foundation.NSURL
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UniformTypeIdentifiers.UTTypeItem
import platform.darwin.NSObject

@Composable
actual fun rememberFileSaver(onDone: (saved: Boolean) -> Unit): (uri: String, name: String, mimeType: String) -> Unit {
    val done by rememberUpdatedState(onDone)
    // The picker does not keep its delegate alive.
    val delegate = remember { PickerDelegate { done(it != null) } }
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

private class PickerDelegate(private val onPicked: (NSURL?) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) =
        onPicked(didPickDocumentsAtURLs.firstOrNull() as? NSURL)
}
