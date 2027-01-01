package org.calamares.miga.data.update

import androidx.compose.runtime.Composable

/** Where this copy of the app came from and what that place offers. By default, nothing: the store updates it. */
interface AppStore {
    /** A newer version the app should announce; null when there is none, or when the store takes care of it. */
    suspend fun newVersion(): AvailableUpdate? = null

    /** What "Update" does with it. */
    @Composable
    fun rememberUpdateAction(): (AvailableUpdate) -> Unit = {}

    /** Whether it may belong to one of the beta testers of Google Play (see [TesterThanks]). */
    val hasTesters: Boolean get() = false

    /** To call when a recipe has been cooked, a good moment to ask for a rating in the store. */
    @Composable
    fun rememberRatingRequest(): () -> Unit = {}
}

/** Reports of crashes, kept in the phone for the user to share if they want (see PRIVACY.md). */
interface CrashReports {
    /** The last one, while it has not been dismissed. */
    fun pending(): String?

    fun dismiss()
}
