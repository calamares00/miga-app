package org.calamares.miga.ui.security

import androidx.compose.runtime.Composable
import kotlin.coroutines.resume
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.suspendCancellableCoroutine
import org.calamares.miga.L10n
import org.calamares.miga.R
import platform.LocalAuthentication.LAContext
import platform.LocalAuthentication.LAPolicyDeviceOwnerAuthentication

@Composable
actual fun rememberAppLock(): AppLock = AppleLock

/** Face ID, Touch ID or the phone's code. */
@OptIn(ExperimentalForeignApi::class)
private object AppleLock : AppLock {
    override fun isAvailable(): Boolean = LAContext().canEvaluatePolicy(LAPolicyDeviceOwnerAuthentication, null)

    override suspend fun unlock(): Boolean = suspendCancellableCoroutine { continuation ->
        // A new one each time: a used one would answer yes without asking.
        val context = LAContext()
        context.evaluatePolicy(LAPolicyDeviceOwnerAuthentication, L10n.str(R.string.unlock_app_continue)) { unlocked, _ ->
            if (continuation.isActive) continuation.resume(unlocked)
        }
        continuation.invokeOnCancellation { context.invalidate() }
    }
}
