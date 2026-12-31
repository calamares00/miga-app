package android.content

import android.net.Uri
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIPasteboard
import kotlin.reflect.KClass

// The Android classes the shared screens import, reduced to what they do with them: open a web
// page and copy a text. Moving the code for good means an interface with an
// Android and an iPhone side.

object Context {
    val applicationContext get() = this
    fun startActivity(intent: Intent) {
        NSURL.URLWithString(intent.uri.text)?.let { UIApplication.sharedApplication.openURL(it, emptyMap<Any?, Any>(), null) }
    }
    fun <T : Any> getSystemService(@Suppress("UNUSED_PARAMETER") type: KClass<T>): ClipboardManager? = ClipboardManager
}

class Intent(@Suppress("UNUSED_PARAMETER") action: String, val uri: Uri) {
    fun addCategory(@Suppress("UNUSED_PARAMETER") category: String) = this

    companion object {
        const val ACTION_VIEW = "view"
        const val CATEGORY_BROWSABLE = "browsable"
    }
}

class ClipData private constructor(val text: String) {
    companion object {
        fun newPlainText(@Suppress("UNUSED_PARAMETER") label: String, text: String) = ClipData(text)
    }
}

object ClipboardManager {
    fun setPrimaryClip(clip: ClipData) {
        UIPasteboard.generalPasteboard.string = clip.text
    }
}
