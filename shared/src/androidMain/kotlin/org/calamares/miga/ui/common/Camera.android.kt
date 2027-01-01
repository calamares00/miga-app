package org.calamares.miga.ui.common

import android.content.Context
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID
import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.bestEffort

/**
 * With the system's camera app, which writes into a new file of the app.
 *
 * The barcode scanner library adds the CAMERA permission to the app, and Android refuses to start
 * the camera app (SecurityException) for an app that declares CAMERA without holding it: denied,
 * or revoked by the system because it was not used for a while. So the permission is asked first
 * when missing. If the user refuses, a dialog explains it and offers Miga's system settings, the
 * only way back once Android stops asking ("Don't ask again"); the gallery is still there. A dialog
 * rather than a toast: toasts are cut at two lines since Android 12. The target path survives the
 * activity being recreated while the camera app is in front.
 */
@Composable
actual fun rememberCamera(onPhoto: (uri: String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val currentOnPhoto by rememberUpdatedState(onPhoto)
    var pendingPath by rememberSaveable { mutableStateOf<String?>(null) }
    var showPermissionDialog by rememberSaveable { mutableStateOf(false) }
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val path = pendingPath
        pendingPath = null
        if (success && path != null) currentOnPhoto(path)
    }
    val openCamera = {
        val (contentUri, filePath) = newPhotoFile(context)
        pendingPath = filePath
        try {
            takePicture.launch(contentUri)
        } catch (e: SecurityException) {
            pendingPath = null
            showPermissionDialog = true
        } catch (e: ActivityNotFoundException) {
            pendingPath = null
            showNotice(L10n.str(R.string.no_camera_app))
        }
    }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) openCamera() else showPermissionDialog = true
    }
    if (showPermissionDialog) {
        AlertDialog(
            onDismissRequest = { showPermissionDialog = false },
            title = { Text(L10n.str(R.string.camera_permission_title)) },
            text = { Text(L10n.str(R.string.camera_permission_needed)) },
            confirmButton = {
                TextButton(onClick = {
                    showPermissionDialog = false
                    val settings = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    bestEffort { context.startActivity(settings) }
                }) { Text(L10n.str(R.string.open_app_settings)) }
            },
            dismissButton = { TextButton(onClick = { showPermissionDialog = false }) { Text(L10n.str(R.string.close)) } }
        )
    }
    return remember(takePicture, askPermission) {
        {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) openCamera()
            else askPermission.launch(Manifest.permission.CAMERA)
        }
    }
}

/**
 * An empty file of the app for the camera to write into: its `content://` address (through
 * FileProvider, needed by the camera) and the one of any other photo.
 */
private fun newPhotoFile(context: Context): Pair<Uri, String> {
    val file = File(context.filesDir, "photos/${UUID.randomUUID()}.jpg").apply { parentFile?.mkdirs() }
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file) to "file://${file.absolutePath}"
}
