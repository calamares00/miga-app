package org.calamares.miga.ui.security

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Log
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import org.calamares.miga.bestEffort

/**
 * Android Keystore key that only works right after the user unlocks with a fingerprint, face or
 * the screen lock, so the app lock cannot be passed by faking the prompt's success callback (with
 * hooking tools): unlocking needs [confirm] to encrypt with the key, which the secure hardware
 * refuses without a real authentication.
 *
 * Android 11+ ties each use to one prompt ([cipherForPrompt] goes in its CryptoObject). Before, a
 * CryptoObject cannot be combined with the screen lock, so the key works for a few seconds after
 * any authentication instead and is used once the prompt succeeds.
 */
internal object AppLockKey {

    private const val ALIAS = "miga_app_lock"
    private const val KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val VALIDITY_SECONDS = 10
    private val CHALLENGE = "miga-app-lock".toByteArray()

    /** Whether each use is tied to a prompt through its CryptoObject (Android 11+). */
    val perPrompt: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    /**
     * A cipher ready for the prompt's CryptoObject (Android 11+), or null when the key cannot be
     * used on this device.
     */
    fun cipherForPrompt(): Cipher? = if (perPrompt) initCipher() else null

    /**
     * True when the key encrypts: with [cipher], the one the prompt returned, or (before Android
     * 11) a new one, which only works for a few seconds after an authentication.
     */
    fun confirm(cipher: Cipher?): Boolean = try {
        val ready = cipher ?: if (perPrompt) null else initCipher()
        ready != null && ready.doFinal(CHALLENGE).isNotEmpty()
    } catch (e: Exception) {
        Log.w("AppLockKey", "The app lock key did not confirm the authentication", e)
        false
    }

    /**
     * Whether the Keystore works on this device. On the few where it does not, the lock still
     * asks for the prompt but cannot check its result with the key.
     */
    fun available(): Boolean = runCatching { key() }.isSuccess

    private fun initCipher(): Cipher? = try {
        Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
    } catch (_: KeyPermanentlyInvalidatedException) {
        // A fingerprint or face was added or the screen lock removed: a new key, which the next
        // authentication unlocks.
        deleteKey()
        runCatching { Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) } }.getOrNull()
    } catch (e: Exception) {
        // Before Android 11 this is also how a missing authentication shows (the key refuses).
        Log.w("AppLockKey", "Could not prepare the app lock key", e)
        null
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
            .apply {
                if (perPrompt) {
                    setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
                } else {
                    @Suppress("DEPRECATION") // the only way before Android 11
                    setUserAuthenticationValidityDurationSeconds(VALIDITY_SECONDS)
                }
            }
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).run {
            init(spec)
            generateKey()
        }
    }

    private fun deleteKey() {
        bestEffort { KeyStore.getInstance(KEYSTORE).apply { load(null) }.deleteEntry(ALIAS) }
    }
}
