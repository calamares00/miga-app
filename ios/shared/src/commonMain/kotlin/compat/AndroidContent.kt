package android.content

import android.net.Uri
import org.calamares.miga.appFile
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIPasteboard
import kotlin.reflect.KClass

// The Android classes the shared screens import, reduced to what they do with them: open a web
// page, copy a text and read a bundled file. Moving the code for good means an interface with an
// Android and an iPhone side.

object Context {
    val applicationContext get() = this
    val assets = Assets
    fun startActivity(intent: Intent) {
        NSURL.URLWithString(intent.uri.text)?.let { UIApplication.sharedApplication.openURL(it, emptyMap<Any?, Any>(), null) }
    }
    fun <T : Any> getSystemService(@Suppress("UNUSED_PARAMETER") type: KClass<T>): ClipboardManager? = ClipboardManager
}

object Assets {
    fun open(path: String) = Asset(appFile(path).orEmpty())
}

class Asset(private val text: String) {
    fun bufferedReader() = this
    fun <T> use(block: (Asset) -> T): T = block(this)
    fun readText() = text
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
