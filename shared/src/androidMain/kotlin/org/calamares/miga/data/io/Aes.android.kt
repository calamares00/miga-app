package org.calamares.miga.data.io

import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

actual fun secureRandom(size: Int): ByteArray = ByteArray(size).also { SecureRandom().nextBytes(it) }

actual fun passwordKey(password: CharArray, salt: ByteArray, iterations: Int, size: Int): ByteArray {
    val spec = PBEKeySpec(password, salt, iterations, size * 8)
    try {
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    } finally {
        spec.clearPassword()
    }
}

actual fun aesGcmEncrypt(key: ByteArray, nonce: ByteArray, authenticated: ByteArray, plain: ByteArray): ByteArray =
    gcm(Cipher.ENCRYPT_MODE, key, nonce, authenticated).doFinal(plain)

actual fun aesGcmDecrypt(key: ByteArray, nonce: ByteArray, authenticated: ByteArray, encrypted: ByteArray): ByteArray? = try {
    gcm(Cipher.DECRYPT_MODE, key, nonce, authenticated).doFinal(encrypted)
} catch (_: AEADBadTagException) {
    null
}

private fun gcm(mode: Int, key: ByteArray, nonce: ByteArray, authenticated: ByteArray): Cipher =
    Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BYTES * 8, nonce))
        updateAAD(authenticated)
    }
