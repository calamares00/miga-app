package org.calamares.miga.data.review

import android.app.Activity

/** No store to rate in outside Google Play: nothing to ask. */
object ReviewPrompt {

    @Suppress("UNUSED_PARAMETER")
    suspend fun request(activity: Activity) = Unit
}
