package org.calamares.miga.data.share

import org.calamares.miga.R
import org.calamares.miga.L10n
import org.calamares.miga.android.BuildConfig

/**
 * The line added at the end of a recipe or list shared as text: who made it and where to get Miga.
 * The Play link carries a referrer, so Play Console counts the installs that come from shares.
 */
object ShareSignature {

    private const val PLAY_PACKAGE = "org.calamares.miga"
    private const val WEBSITE = "https://miga.calamares.org"

    /** Where to get the app; [medium] tells apart what was shared (recipe, list...). */
    fun link(medium: String, flavor: String = BuildConfig.FLAVOR): String =
        if (flavor == "fdroid") WEBSITE
        else "https://play.google.com/store/apps/details?id=$PLAY_PACKAGE&referrer=utm_source%3Dshare%26utm_medium%3D$medium"

    fun text(medium: String): String = L10n.str(R.string.share_signature_x, link(medium))
}
