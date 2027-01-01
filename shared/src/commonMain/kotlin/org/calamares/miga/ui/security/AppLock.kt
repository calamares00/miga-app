package org.calamares.miga.ui.security

import androidx.compose.runtime.Composable

/** The phone's own way of knowing it is the user: fingerprint, face or its code. */
interface AppLock {
    /** False when the phone has none set up. */
    fun isAvailable(): Boolean

    /** Asks, and gives true only when it was the user. */
    suspend fun unlock(): Boolean
}

@Composable
expect fun rememberAppLock(): AppLock
