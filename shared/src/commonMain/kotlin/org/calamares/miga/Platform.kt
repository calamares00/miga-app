package org.calamares.miga

import kotlinx.coroutines.CoroutineDispatcher

// What shared code needs from each system: the Java classes on Android, Foundation on iPhone.

/** Letters and their accents apart (Unicode NFD), so the accents can be removed. */
expect fun String.decomposed(): String

/** Language of the system ("es"), for when the app has not chosen one yet. */
expect fun systemLanguage(): String

/** Country of the system ("ES"); null when it has none. */
expect fun systemCountry(): String?

/** Every ISO 3166-1 alpha-2 country code ("ES", "MX"). */
expect fun countryCodes(): Set<String>

/** Name of a country in a language ("MX", "es" -> "México"); null when the system has none. */
expect fun countryDisplayName(countryCode: String, language: String): String?

/** Milliseconds since 1970. */
expect fun nowMillis(): Long

/** The phone's maker and model, as each system tells them ("Google", "Pixel 8"). */
expect val phoneMaker: String
expect val phoneModel: String

/** The processor the app runs on ("arm64-v8a"); null when unknown. */
expect val phoneArchitecture: String?

/** Where disk and network work runs. */
internal expect val ioDispatcher: CoroutineDispatcher

/** SHA-256 of [bytes], in lower case hexadecimal. */
expect fun sha256Hex(bytes: ByteArray): String

/** A map several threads can read and write at once, for values that are only worth computing once. */
expect class SharedCache<K : Any, V : Any>() {
    val size: Int
    operator fun get(key: K): V?
    operator fun set(key: K, value: V)
    fun remove(key: K): V?
    fun clear()
}

inline fun <K : Any, V : Any> SharedCache<K, V>.getOrPut(key: K, compute: () -> V): V = this[key] ?: compute().also { this[key] = it }
