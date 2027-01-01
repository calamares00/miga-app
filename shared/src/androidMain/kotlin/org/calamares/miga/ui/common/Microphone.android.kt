package org.calamares.miga.ui.common

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.core.content.ContextCompat
import org.calamares.miga.data.local.AppContext

@Composable
actual fun rememberMicrophone(onAnswer: (Boolean) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), onAnswer)
    return {
        if (ContextCompat.checkSelfPermission(AppContext.app, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) onAnswer(true)
        else launcher.launch(Manifest.permission.RECORD_AUDIO)
    }
}
