package org.calamares.miga.data.review

import android.app.Activity
import com.google.android.play.core.review.ReviewManagerFactory
import com.google.android.play.core.ktx.launchReview
import com.google.android.play.core.ktx.requestReview
import kotlinx.coroutines.CancellationException
import org.calamares.miga.data.remote.AppInstallSource

/** Google Play's in-app rating card. Play decides whether it shows; nothing happens on failure. */
object ReviewPrompt {

    suspend fun request(activity: Activity) {
        if (!AppInstallSource.isGooglePlay(activity)) return
        val manager = ReviewManagerFactory.create(activity)
        try {
            manager.launchReview(activity, manager.requestReview())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // No Play services, quota used, offline...: the user is never bothered about it.
        }
    }
}
