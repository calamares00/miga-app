package org.calamares.miga.data.local

import kotlin.io.encoding.Base64
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import org.calamares.miga.data.io.toByteArray
import org.calamares.miga.data.io.toNSData
import org.calamares.miga.data.support.Lock
import platform.CoreCrypto.CCCrypt
import platform.CoreCrypto.CCHmac
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH
import platform.CoreCrypto.kCCAlgorithmAES
import platform.CoreCrypto.kCCBlockSizeAES128
import platform.CoreCrypto.kCCDecrypt
import platform.CoreCrypto.kCCEncrypt
import platform.CoreCrypto.kCCHmacAlgSHA256
import platform.CoreCrypto.kCCKeySizeAES256
import platform.CoreCrypto.kCCOptionPKCS7Padding
import platform.CoreCrypto.kCCSuccess
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecRandomCopyBytes
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecRandomDefault
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import platform.posix.size_tVar

/** The key is in the iPhone's Keychain, marked to stay on this phone: it is in no backup. */
actual object TokenCipher {
    private val lock = Lock()
    private var key: ByteArray? = null

    actual fun encrypt(plainText: String): String = SealedText.seal(plainText, key())

    actual fun decrypt(encoded: String): String? = runCatching { SealedText.open(encoded, key()) }.getOrNull()

    private fun key(): ByteArray = lock.locked {
        key ?: (Keychain.read() ?: randomBytes(SealedText.KEY_BYTES).also(Keychain::add)).also { key = it }
    }
}

/**
 * Text encrypted with AES-256-CBC and signed with HMAC-SHA256, the encryption Apple offers without
 * Swift: Base64 of the initialization vector, the encrypted text and the signature of both.
 */
@OptIn(ExperimentalForeignApi::class)
internal object SealedText {
    private val AES_KEY = kCCKeySizeAES256.toInt()
    private val IV_BYTES = kCCBlockSizeAES128.toInt()
    private const val MAC_BYTES = CC_SHA256_DIGEST_LENGTH

    /** Half of the key encrypts and the other half signs. */
    val KEY_BYTES = AES_KEY * 2

    fun seal(plainText: String, key: ByteArray): String {
        val iv = randomBytes(IV_BYTES)
        val signed = iv + aes(kCCEncrypt, plainText.encodeToByteArray(), key, iv)
        return Base64.encode(signed + mac(signed, key))
    }

    /** Null when it was changed, or sealed with another key. */
    fun open(encoded: String, key: ByteArray): String? {
        val bytes = Base64.decode(encoded)
        if (bytes.size < IV_BYTES + MAC_BYTES) return null
        val signed = bytes.copyOf(bytes.size - MAC_BYTES)
        if (!sameBytes(mac(signed, key), bytes.copyOfRange(signed.size, bytes.size))) return null
        return aes(kCCDecrypt, signed.copyOfRange(IV_BYTES, signed.size), key, signed.copyOf(IV_BYTES)).decodeToString()
    }

    private fun sameBytes(a: ByteArray, b: ByteArray): Boolean = a.size == b.size && a.indices.fold(0) { found, i -> found or (a[i].toInt() xor b[i].toInt()) } == 0

    private fun aes(operation: UInt, input: ByteArray, key: ByteArray, iv: ByteArray): ByteArray = memScoped {
        val out = ByteArray(input.size + IV_BYTES)
        val written = alloc<size_tVar>()
        val status = key.pointed { keyAt ->
            iv.pointed { ivAt ->
                input.pointed { inputAt ->
                    out.pointed { outAt ->
                        CCCrypt(
                            operation, kCCAlgorithmAES, kCCOptionPKCS7Padding, keyAt, AES_KEY.convert(), ivAt,
                            inputAt, input.size.convert(), outAt, out.size.convert(), written.ptr
                        )
                    }
                }
            }
        }
        check(status == kCCSuccess) { "AES failed: $status" }
        out.copyOf(written.value.toInt())
    }

    private fun mac(bytes: ByteArray, key: ByteArray): ByteArray = ByteArray(MAC_BYTES).also { out ->
        key.copyOfRange(AES_KEY, key.size).pointed { keyAt ->
            bytes.pointed { bytesAt ->
                out.pointed { outAt -> CCHmac(kCCHmacAlgSHA256, keyAt, (key.size - AES_KEY).convert(), bytesAt, bytes.size.convert(), outAt) }
            }
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
internal fun randomBytes(size: Int): ByteArray = ByteArray(size).also { bytes ->
    check(bytes.pointed { SecRandomCopyBytes(kSecRandomDefault, size.convert(), it) } == errSecSuccess) { "No random bytes" }
}

/** An empty array has no first byte to point at, so one of its own is given. */
@OptIn(ExperimentalForeignApi::class)
private inline fun <R> ByteArray.pointed(block: (CPointer<ByteVar>) -> R): R =
    (if (isEmpty()) ByteArray(1) else this).usePinned { block(it.addressOf(0)) }

/** The one key of [TokenCipher] in the Keychain. */
@OptIn(ExperimentalForeignApi::class)
private object Keychain {
    private const val SERVICE = "org.calamares.miga"
    private const val ACCOUNT = "token-key"

    /** Null when there is none yet; fails when it cannot be read now, so it is not replaced by another. */
    fun read(): ByteArray? = memScoped {
        val found = alloc<CFTypeRefVar>()
        val status = withItem({ CFDictionarySetValue(it, kSecReturnData, kCFBooleanTrue); CFDictionarySetValue(it, kSecMatchLimit, kSecMatchLimitOne) }) {
            SecItemCopyMatching(it, found.ptr)
        }
        if (status == errSecItemNotFound) return null
        check(status == errSecSuccess) { "Keychain: $status" }
        (CFBridgingRelease(found.value) as NSData).toByteArray()
    }

    fun add(key: ByteArray) {
        val data = CFBridgingRetain(key.toNSData())
        val status = withItem({
            CFDictionarySetValue(it, kSecValueData, data)
            // Readable by a sync in the background too, once the phone was unlocked after starting.
            CFDictionarySetValue(it, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
        }) { SecItemAdd(it, null) }
        CFRelease(data)
        check(status == errSecSuccess) { "Keychain: $status" }
    }

    private fun withItem(fill: (CFMutableDictionaryRef?) -> Unit, use: (CFMutableDictionaryRef?) -> Int): Int {
        val service = CFBridgingRetain(SERVICE)
        val account = CFBridgingRetain(ACCOUNT)
        val item = CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
        CFDictionarySetValue(item, kSecClass, kSecClassGenericPassword)
        CFDictionarySetValue(item, kSecAttrService, service)
        CFDictionarySetValue(item, kSecAttrAccount, account)
        fill(item)
        return use(item).also { listOf(item, service, account).forEach { CFRelease(it) } }
    }
}
