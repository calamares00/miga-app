package org.calamares.miga

// What shared code needs from each system: the Java classes on Android, Foundation on iPhone.

/** Letters and their accents apart (Unicode NFD), so the accents can be removed. */
expect fun String.decomposed(): String

/** Language of the system ("es"), for when the app has not chosen one yet. */
expect fun systemLanguage(): String

/** Every ISO 3166-1 alpha-2 country code ("ES", "MX"). */
expect fun countryCodes(): Set<String>

/** Name of a country in a language ("MX", "es" -> "México"); null when the system has none. */
expect fun countryDisplayName(countryCode: String, language: String): String?

/** SHA-256 of [bytes], in lower case hexadecimal. */
expect fun sha256Hex(bytes: ByteArray): String

/** A map several threads can read and write at once, for values that are only worth computing once. */
expect class SharedCache<K : Any, V : Any>() {
    val size: Int
    operator fun get(key: K): V?
    operator fun set(key: K, value: V)
    fun clear()
}

inline fun <K : Any, V : Any> SharedCache<K, V>.getOrPut(key: K, compute: () -> V): V = this[key] ?: compute().also { this[key] = it }
