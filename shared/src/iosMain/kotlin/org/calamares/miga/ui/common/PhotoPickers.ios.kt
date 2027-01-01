package org.calamares.miga.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlin.coroutines.resume
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.data.io.toByteArray
import org.calamares.miga.data.local.AppFiles
import org.calamares.miga.data.local.savePhoto
import org.calamares.miga.data.support.AppDispatchers
import platform.Foundation.NSData
import platform.Foundation.NSItemProvider
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImagePickerController
import platform.UIKit.UIImagePickerControllerDelegateProtocol
import platform.UIKit.UIImagePickerControllerOriginalImage
import platform.UIKit.UIImagePickerControllerSourceType
import platform.UIKit.UINavigationControllerDelegateProtocol
import platform.UniformTypeIdentifiers.UTTypeImage
import platform.darwin.NSObject

@Composable
actual fun rememberPhotoPicker(onPicked: (uri: String) -> Unit): () -> Unit = rememberPhotosPicker(1) { onPicked(it.first()) }

@Composable
actual fun rememberPhotosPicker(max: Int, onPicked: (uris: List<String>) -> Unit): () -> Unit {
    val picked by rememberUpdatedState(onPicked)
    val scope = rememberCoroutineScope()
    // The picker does not keep its delegate alive.
    val delegate = remember { PhotosDelegate(scope) { picked(it) } }
    return {
        // It shows the photos without asking for permission: the app only gets the chosen ones.
        val configuration = PHPickerConfiguration().apply {
            selectionLimit = max.toLong()
            filter = PHPickerFilter.imagesFilter
        }
        val picker = PHPickerViewController(configuration)
        picker.delegate = delegate
        topController()?.presentViewController(picker, true, null)
    }
}

private class PhotosDelegate(
    private val scope: CoroutineScope,
    private val onPicked: (List<String>) -> Unit
) : NSObject(), PHPickerViewControllerDelegateProtocol {
    override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
        picker.dismissViewControllerAnimated(true, null)
        scope.launch {
            val photos = didFinishPicking.mapNotNull { (it as PHPickerResult).itemProvider.copyPhoto() }
            if (photos.isNotEmpty()) onPicked(photos)
        }
    }
}

/** A copy of the photo in the cache, as it is (HEIC, JPEG...): it is prepared when it is opened. */
private suspend fun NSItemProvider.copyPhoto(): String? {
    val data = suspendCancellableCoroutine<NSData?> { continuation ->
        loadDataRepresentationForTypeIdentifier(UTTypeImage.identifier) { data, _ -> continuation.resume(data) }
    } ?: return null
    return withContext(AppDispatchers.io) {
        AppFiles.cached("picked", Uuid.random().toString()).takeIf { AppFiles.write(it, data.toByteArray()) }
    }
}

@Composable
actual fun rememberCamera(onPhoto: (uri: String) -> Unit): () -> Unit {
    val taken by rememberUpdatedState(onPhoto)
    val delegate = remember { CameraDelegate { taken(it) } }
    return {
        val camera = UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera
        if (UIImagePickerController.isSourceTypeAvailable(camera)) {
            val picker = UIImagePickerController()
            picker.sourceType = camera
            picker.delegate = delegate
            topController()?.presentViewController(picker, true, null)
        } else {
            showNotice(L10n.str(R.string.no_camera_app))
        }
    }
}

private class CameraDelegate(private val onPhoto: (String) -> Unit) :
    NSObject(), UIImagePickerControllerDelegateProtocol, UINavigationControllerDelegateProtocol {

    override fun imagePickerController(picker: UIImagePickerController, didFinishPickingMediaWithInfo: Map<Any?, *>) {
        picker.dismissViewControllerAnimated(true, null)
        val image = didFinishPickingMediaWithInfo[UIImagePickerControllerOriginalImage] as? UIImage ?: return
        UIImageJPEGRepresentation(image, 0.95)?.let { AppFiles.savePhoto(it.toByteArray()) }?.let(onPhoto)
    }

    override fun imagePickerControllerDidCancel(picker: UIImagePickerController) = picker.dismissViewControllerAnimated(true, null)
}
