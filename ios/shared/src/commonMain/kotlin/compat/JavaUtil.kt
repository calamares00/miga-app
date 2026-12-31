package java.util

import platform.Foundation.ISOCountryCodes
import platform.Foundation.NSLocale
import platform.Foundation.NSLocaleCountryCode
import platform.Foundation.NSUUID
import platform.Foundation.countryCode
import platform.Foundation.currentLocale
import platform.Foundation.languageCode
import platform.Foundation.localeIdentifier
import platform.Foundation.preferredLanguages

/** The JVM class the shared code imports, over Foundation. */
class Locale(val ns: NSLocale) {
    val language: String get() = ns.languageCode
    val country: String get() = ns.countryCode.orEmpty()
    fun toLanguageTag(): String = ns.localeIdentifier.replace('_', '-')
    fun getDisplayCountry(shownIn: Locale): String = shownIn.ns.displayNameForKey(NSLocaleCountryCode, country).orEmpty()

    class Builder {
        private var region = ""
        fun setRegion(code: String) = apply { region = code }
        fun build() = Locale(NSLocale("und_$region"))
    }

    companion object {
        val ENGLISH = Locale(NSLocale("en"))
        val ROOT = Locale(NSLocale("en_US_POSIX"))
        val US = Locale(NSLocale("en_US"))
        fun forLanguageTag(tag: String) = Locale(NSLocale(tag))
        fun getISOCountries(): Array<String> = NSLocale.ISOCountryCodes.map { it.toString() }.toTypedArray()
        fun getDefault(): Locale = Locale(NSLocale.preferredLanguages.firstOrNull()?.let { NSLocale(it.toString()) } ?: NSLocale.currentLocale)
    }
}

class UUID private constructor(private val text: String) {
    override fun toString() = text

    companion object {
        fun randomUUID() = UUID(NSUUID().UUIDString.lowercase())
    }
}
