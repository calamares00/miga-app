package org.calamares.miga.data.update

import org.calamares.miga.data.remote.AppUpdateClient

/**
 * Whether this build is a stable version or a beta: a version newer than the latest stable
 * release (the GitHub Release that is not a prerelease, which is also what Google Play
 * production gets) is still in the open beta. Pure, so it can be unit tested.
 */
object AppChannel {

    /** "1.1.10 · Beta"-style label parts: the version, and whether it is a beta. */
    data class Label(val version: String, val beta: Boolean)

    /** [latestStable] null (never known: no connection yet) shows the version alone. */
    fun label(current: String, latestStable: String?): Label =
        Label(current.removePrefix("v"), latestStable != null && AppUpdateClient.isNewer(current, latestStable))
}
