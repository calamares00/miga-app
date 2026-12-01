package org.calamares.miga.ui.security

import org.calamares.miga.L10n
import org.calamares.miga.R
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.calamares.miga.data.support.AppDispatchers

private const val ALLOWED_AUTHENTICATORS =
    BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL

/** Wraps [BiometricPrompt] so it can be awaited from a suspend function. */
object BiometricAuthenticator {

    fun canAuthenticate(activity: FragmentActivity): Boolean =
        BiometricManager.from(activity).canAuthenticate(ALLOWED_AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS

    /**
     * Shows the prompt and returns true only when the user authenticated and the app lock key
     * ([AppLockKey]) confirms it, so a faked success callback does not unlock.
     */
    suspend fun authenticate(activity: FragmentActivity): Boolean {
        // On the rare device whose Keystore does not work, the prompt's answer is all there is.
        // Creating the key can take a moment on some devices: off the main thread.
        val keyAvailable = withContext(AppDispatchers.default) { AppLockKey.available() }
        val cipher = if (keyAvailable) withContext(AppDispatchers.default) { AppLockKey.cipherForPrompt() } else null
        if (keyAvailable && AppLockKey.perPrompt && cipher == null) return false
        return suspendCancellableCoroutine { continuation ->
            val executor = ContextCompat.getMainExecutor(activity)
            val callback = object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    val unlocked = !keyAvailable || AppLockKey.confirm(result.cryptoObject?.cipher)
                    if (continuation.isActive) continuation.resume(unlocked)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (continuation.isActive) continuation.resume(false)
                }
            }

            val prompt = BiometricPrompt(activity, executor, callback)
            val promptInfo = BiometricPrompt.PromptInfo.Builder()
                .setTitle(L10n.str(R.string.unlock_miga))
                .setAllowedAuthenticators(ALLOWED_AUTHENTICATORS)
                .build()

            continuation.invokeOnCancellation { prompt.cancelAuthentication() }
            if (cipher != null) prompt.authenticate(promptInfo, BiometricPrompt.CryptoObject(cipher)) else prompt.authenticate(promptInfo)
        }
    }
}
