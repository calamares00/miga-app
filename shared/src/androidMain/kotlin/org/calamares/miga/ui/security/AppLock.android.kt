package org.calamares.miga.ui.security

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.fragment.app.FragmentActivity

@Composable
actual fun rememberAppLock(): AppLock {
    val activity = LocalActivity.current as? FragmentActivity
    return remember(activity) {
        object : AppLock {
            override fun isAvailable(): Boolean = activity != null && BiometricAuthenticator.canAuthenticate(activity)
            override suspend fun unlock(): Boolean = activity != null && BiometricAuthenticator.authenticate(activity)
        }
    }
}
