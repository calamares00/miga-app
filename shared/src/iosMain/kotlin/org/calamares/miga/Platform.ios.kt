package org.calamares.miga

import platform.Foundation.currentLocale
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.CoreCrypto.CC_SHA256
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH
import platform.Foundation.ISOCountryCodes
import platform.Foundation.NSDate
import platform.Foundation.timeIntervalSince1970
import platform.UIKit.UIDevice
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import platform.Foundation.NSLocale
import platform.Foundation.NSLocaleCountryCode
import platform.Foundation.NSRecursiveLock
import platform.Foundation.NSString
import platform.Foundation.decomposedStringWithCanonicalMapping
import platform.Foundation.preferredLanguages

@Suppress("CAST_NEVER_SUCCEEDS") // Kotlin/Native bridges String and NSString; the compiler does not know.
actual fun String.decomposed(): String = (this as NSString).decomposedStringWithCanonicalMapping

actual fun systemLanguage(): String =
    NSLocale.preferredLanguages.firstOrNull()?.toString()?.substringBefore('-') ?: "en"

actual fun systemCountry(): String? = NSLocale.currentLocale.objectForKey(NSLocaleCountryCode)?.toString()?.ifBlank { null }

actual fun countryCodes(): Set<String> = NSLocale.ISOCountryCodes.map { it.toString() }.toSet()

actual fun countryDisplayName(countryCode: String, language: String): String? =
    NSLocale(language).displayNameForKey(NSLocaleCountryCode, countryCode)?.ifBlank { null }

actual fun nowMillis(): Long = (NSDate().timeIntervalSince1970 * 1000).toLong()

actual val phoneMaker: String get() = "Apple"
actual val phoneModel: String get() = UIDevice.currentDevice.model
actual val phoneArchitecture: String? get() = "arm64"

internal actual val ioDispatcher: CoroutineDispatcher get() = Dispatchers.IO

@OptIn(ExperimentalForeignApi::class)
actual fun sha256Hex(bytes: ByteArray): String {
    val digest = UByteArray(CC_SHA256_DIGEST_LENGTH)
    // An empty array has no first element to point at.
    val input = if (bytes.isEmpty()) ByteArray(1) else bytes
    input.usePinned { from -> digest.usePinned { to -> CC_SHA256(from.addressOf(0), bytes.size.convert(), to.addressOf(0)) } }
    return digest.toHexString()
}

actual class SharedCache<K : Any, V : Any> {
    private val map = HashMap<K, V>()
    private val lock = NSRecursiveLock()

    private inline fun <T> locked(action: () -> T): T {
        lock.lock()
        try {
            return action()
        } finally {
            lock.unlock()
        }
    }

    actual val size: Int get() = locked { map.size }
    actual operator fun get(key: K): V? = locked { map[key] }
    actual operator fun set(key: K, value: V) = locked { map[key] = value }
    actual fun remove(key: K): V? = locked { map.remove(key) }
    actual fun clear() = locked { map.clear() }
}
