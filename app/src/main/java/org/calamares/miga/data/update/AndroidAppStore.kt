package org.calamares.miga.data.update

import android.content.Context
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import org.calamares.miga.android.BuildConfig
import org.calamares.miga.data.remote.AppInstallSource
import org.calamares.miga.data.review.ReviewPolicy
import org.calamares.miga.data.review.ReviewPrompt

/** Google Play or GitHub Releases, as each build updates (see UpdateSource and ReviewPrompt in src/play and src/fdroid). */
class AndroidAppStore(private val context: Context) : AppStore {
    override suspend fun newVersion(): AvailableUpdate? = UpdateSource.check(context)

    @Composable
    override fun rememberUpdateAction(): (AvailableUpdate) -> Unit = UpdateSource.rememberUpdateAction()

    /** Only the Play build installed from Play: there the testing programme exists. */
    override val hasTesters: Boolean get() = BuildConfig.FLAVOR == "play" && AppInstallSource.isGooglePlay(context)

    @Composable
    override fun rememberRatingRequest(): () -> Unit {
        val activity = LocalActivity.current
        val scope = rememberCoroutineScope()
        return { if (ReviewPolicy.onCooked(context)) activity?.let { scope.launch { ReviewPrompt.request(it) } } }
    }
}
