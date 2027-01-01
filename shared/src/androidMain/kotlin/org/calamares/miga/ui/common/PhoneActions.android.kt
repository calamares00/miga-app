package org.calamares.miga.ui.common

import android.provider.Settings
import org.calamares.miga.bestEffort
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import androidx.core.net.toUri
import org.calamares.miga.data.local.AppContext

actual fun openUrl(url: String): Boolean = runCatching {
    val action = if (url.startsWith("mailto:")) Intent.ACTION_SENDTO else Intent.ACTION_VIEW
    val intent = Intent(action, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (url.startsWith("http")) intent.addCategory(Intent.CATEGORY_BROWSABLE)
    AppContext.app.startActivity(intent)
}.isSuccess

actual fun copyText(text: String, notice: String?) {
    AppContext.app.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(null, text))
    // Android 13 and later show their own notice.
    if (notice != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) showNotice(notice)
}

actual fun showNotice(text: String) = Toast.makeText(AppContext.app, text, Toast.LENGTH_SHORT).show()

actual fun pasteText(): String? =
    AppContext.app.getSystemService(ClipboardManager::class.java)?.primaryClip
        ?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(AppContext.app)?.toString()

actual fun shareText(text: String, subject: String, title: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    bestEffort { AppContext.app.startActivity(Intent.createChooser(intent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

actual fun shareFile(uri: String, mimeType: String, title: String) {
    val app = AppContext.app
    val file = File(uri.toUri().path ?: return)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    bestEffort { app.startActivity(Intent.createChooser(intent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
}

actual fun clearClipboard() {
    bestEffort {
        val clipboard = AppContext.app.getSystemService(ClipboardManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) clipboard?.clearPrimaryClip()
        else clipboard?.setPrimaryClip(ClipData.newPlainText("", ""))
    }
}

actual fun openAppSettings() {
    bestEffort {
        AppContext.app.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${AppContext.app.packageName}".toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
