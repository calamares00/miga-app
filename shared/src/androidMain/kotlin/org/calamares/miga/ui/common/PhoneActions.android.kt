package org.calamares.miga.ui.common

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.widget.Toast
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
