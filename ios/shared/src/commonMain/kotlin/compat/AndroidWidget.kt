package android.widget

import android.content.Context

/** Nothing shared shows a toast on iPhone yet. */
class Toast {
    fun show() = Unit

    companion object {
        const val LENGTH_SHORT = 0

        @Suppress("UNUSED_PARAMETER")
        fun makeText(context: Context, text: String, length: Int) = Toast()
    }
}
