package org.calamares.miga

import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

actual fun String.decomposed(): String = Normalizer.normalize(this, Normalizer.Form.NFD)

actual fun systemLanguage(): String = Locale.getDefault().language

actual fun countryCodes(): Set<String> = Locale.getISOCountries().toSet()

actual fun countryDisplayName(countryCode: String, language: String): String? =
    runCatching { Locale.Builder().setRegion(countryCode).build() }.getOrNull()
        ?.getDisplayCountry(Locale.forLanguageTag(language))?.ifBlank { null }

actual fun sha256Hex(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()

actual class SharedCache<K : Any, V : Any> {
    private val map = ConcurrentHashMap<K, V>()
    actual val size: Int get() = map.size
    actual operator fun get(key: K): V? = map[key]
    actual operator fun set(key: K, value: V) {
        map[key] = value
    }
    actual fun clear() = map.clear()
}
