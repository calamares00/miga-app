package org.calamares.miga.ui.common

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.core.content.ContextCompat
import org.calamares.miga.data.cook.TimerAlarms
import org.calamares.miga.data.local.AppContext

actual val PHONE_PERMISSIONS: List<PhonePermission> = PhonePermission.entries

@Composable
actual fun rememberPermissions(onAnswer: () -> Unit): Permissions {
    // A permission denied after asking can only be given in Android's settings.
    val asked = remember { mutableSetOf<PhonePermission>() }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onAnswer() }
    return remember(launcher) { AndroidPermissions(launcher, asked) }
}

private class AndroidPermissions(
    private val launcher: ManagedActivityResultLauncher<String, Boolean>,
    private val asked: MutableSet<PhonePermission>
) : Permissions {
    /** Null when Android does not ask: exact alarms, and notifications before Android 13. */
    private fun name(permission: PhonePermission): String? = when (permission) {
        PhonePermission.NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.POST_NOTIFICATIONS else null
        PhonePermission.ALARMS -> null
        PhonePermission.MICROPHONE -> Manifest.permission.RECORD_AUDIO
        PhonePermission.CAMERA -> Manifest.permission.CAMERA
    }

    override fun isGranted(permission: PhonePermission): Boolean =
        if (permission == PhonePermission.ALARMS) TimerAlarms.areExact()
        else name(permission)?.let { ContextCompat.checkSelfPermission(AppContext.app, it) == PackageManager.PERMISSION_GRANTED } ?: true

    override fun ask(permission: PhonePermission) {
        val name = name(permission)
        when {
            permission == PhonePermission.ALARMS -> TimerAlarms.askToBeExact()
            name == null -> Unit
            !asked.add(permission) -> openAppSettings()
            else -> launcher.launch(name)
        }
    }
}
