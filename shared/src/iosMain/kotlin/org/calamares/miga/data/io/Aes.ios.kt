package org.calamares.miga.data.io

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import org.calamares.miga.data.local.randomBytes
import platform.CoreCrypto.CCCryptorCreateWithMode
import platform.CoreCrypto.CCCryptorRefVar
import platform.CoreCrypto.CCCryptorRelease
import platform.CoreCrypto.CCCryptorUpdate
import platform.CoreCrypto.CCKeyDerivationPBKDF
import platform.CoreCrypto.ccNoPadding
import platform.CoreCrypto.kCCAlgorithmAES
import platform.CoreCrypto.kCCEncrypt
import platform.CoreCrypto.kCCModeCTR
import platform.CoreCrypto.kCCModeOptionCTR_BE
import platform.CoreCrypto.kCCPBKDF2
import platform.CoreCrypto.kCCPRFHmacAlgSHA256
import platform.CoreCrypto.kCCSuccess
import platform.posix.size_tVar

actual fun secureRandom(size: Int): ByteArray = randomBytes(size)

@OptIn(ExperimentalForeignApi::class)
actual fun passwordKey(password: CharArray, salt: ByteArray, iterations: Int, size: Int): ByteArray {
    val text = password.concatToString()
    val key = ByteArray(size)
    val status = salt.pointed { saltAt ->
        key.pointed { keyAt ->
            CCKeyDerivationPBKDF(
                kCCPBKDF2, text, text.encodeToByteArray().size.convert(), saltAt.reinterpret(), salt.size.convert(),
                kCCPRFHmacAlgSHA256, iterations.convert(), keyAt.reinterpret(), size.convert()
            )
        }
    }
    check(status == kCCSuccess) { "PBKDF2 failed: $status" }
    return key
}

/** Apple only gives AES-GCM to Swift, so it is put together here from its two public parts. */
actual fun aesGcmEncrypt(key: ByteArray, nonce: ByteArray, authenticated: ByteArray, plain: ByteArray): ByteArray {
    val encrypted = aesCounter(key, nonce, 2, plain)
    return encrypted + tag(key, nonce, authenticated, encrypted)
}

actual fun aesGcmDecrypt(key: ByteArray, nonce: ByteArray, authenticated: ByteArray, encrypted: ByteArray): ByteArray? {
    if (encrypted.size < GCM_TAG_BYTES) return null
    val content = encrypted.copyOf(encrypted.size - GCM_TAG_BYTES)
    val expected = tag(key, nonce, authenticated, content)
    val difference = expected.indices.fold(0) { found, i -> found or (expected[i].toInt() xor encrypted[content.size + i].toInt()) }
    return if (difference == 0) aesCounter(key, nonce, 2, content) else null
}

private fun tag(key: ByteArray, nonce: ByteArray, authenticated: ByteArray, encrypted: ByteArray): ByteArray {
    // Encrypting zeros from the counter 0 of an empty nonce is encrypting a block of zeros.
    val hashKey = aesCounter(key, ByteArray(nonce.size), 0, ByteArray(16))
    return aesCounter(key, nonce, 1, gcmHash(hashKey, authenticated, encrypted))
}

/** AES in counter mode, the same to encrypt and to decrypt, counting from [first]. */
@OptIn(ExperimentalForeignApi::class)
private fun aesCounter(key: ByteArray, nonce: ByteArray, first: Byte, input: ByteArray): ByteArray = memScoped {
    val out = ByteArray(input.size)
    val cryptor = alloc<CCCryptorRefVar>()
    val written = alloc<size_tVar>()
    val start = nonce + byteArrayOf(0, 0, 0, first)
    val created = key.pointed { keyAt ->
        start.pointed { startAt ->
            CCCryptorCreateWithMode(
                kCCEncrypt, kCCModeCTR, kCCAlgorithmAES, ccNoPadding, startAt, keyAt, key.size.convert(), null, 0u, 0, kCCModeOptionCTR_BE, cryptor.ptr
            )
        }
    }
    check(created == kCCSuccess) { "AES failed: $created" }
    val status = input.pointed { inputAt ->
        out.pointed { outAt -> CCCryptorUpdate(cryptor.value, inputAt, input.size.convert(), outAt, out.size.convert(), written.ptr) }
    }
    CCCryptorRelease(cryptor.value)
    check(status == kCCSuccess && written.value.toInt() == input.size) { "AES failed: $status" }
    out
}

/** An empty array has no first byte to point at, so one of its own is given. */
@OptIn(ExperimentalForeignApi::class)
private inline fun <R> ByteArray.pointed(block: (CPointer<ByteVar>) -> R): R =
    (if (isEmpty()) ByteArray(1) else this).usePinned { block(it.addressOf(0)) }
