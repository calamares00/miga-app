package org.calamares.miga

import android.os.Build
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

actual fun String.decomposed(): String = Normalizer.normalize(this, Normalizer.Form.NFD)

actual fun systemLanguage(): String = Locale.getDefault().language

actual fun systemCountry(): String? = Locale.getDefault().country.ifBlank { null }

actual fun countryCodes(): Set<String> = Locale.getISOCountries().toSet()

actual fun countryDisplayName(countryCode: String, language: String): String? =
    runCatching { Locale.Builder().setRegion(countryCode).build() }.getOrNull()
        ?.getDisplayCountry(Locale.forLanguageTag(language))?.ifBlank { null }

actual fun nowMillis(): Long = System.currentTimeMillis()

actual val phoneMaker: String get() = Build.MANUFACTURER.orEmpty()
actual val phoneModel: String get() = Build.MODEL.orEmpty()
actual val phoneArchitecture: String? get() = Build.SUPPORTED_ABIS.firstOrNull()

internal actual val ioDispatcher: CoroutineDispatcher get() = Dispatchers.IO

actual fun sha256Hex(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()

actual class SharedCache<K : Any, V : Any> {
    private val map = ConcurrentHashMap<K, V>()
    actual val size: Int get() = map.size
    actual operator fun get(key: K): V? = map[key]
    actual operator fun set(key: K, value: V) {
        map[key] = value
    }
    actual fun remove(key: K): V? = map.remove(key)
    actual fun clear() = map.clear()
}
