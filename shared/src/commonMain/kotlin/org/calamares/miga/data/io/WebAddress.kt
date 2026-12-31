package org.calamares.miga.data.io

/** The parts of a web address. */
class WebAddress private constructor(
    /** "https", in lower case. */
    val scheme: String,
    /** "www.example.org", as written; null when the address has none ("mailto:..."). */
    val host: String?,
    /** "/receta/pan", with its %xx decoded; empty when there is none. */
    val path: String,
    /** What follows the "?", as written. */
    val query: String?
) {
    companion object {
        private val PARTS = Regex("""^(?:([A-Za-z][A-Za-z0-9+.-]*):)?(?://([^/?#]*))?([^?#]*)(?:\?([^#]*))?(?:#.*)?$""")
        private val NOT_ALLOWED = Regex("""[\s<>"{}|\\^`]|%(?![0-9A-Fa-f]{2})""")

        /** Null when [text] is not an address (it has spaces, say). */
        fun of(text: String): WebAddress? {
            if (NOT_ALLOWED.containsMatchIn(text)) return null
            val (scheme, authority, path, query) = (PARTS.find(text) ?: return null).destructured
            val host = authority.substringAfterLast('@').replace(Regex(":\\d*$"), "")
            return WebAddress(scheme.lowercase(), host.ifEmpty { null }, decodePercent(path), query.takeIf { '?' in text.substringBefore('#') })
        }

        private fun decodePercent(text: String): String =
            Regex("(?:%[0-9A-Fa-f]{2})+").replace(text) { it.value.replace("%", "").hexToByteArray().decodeToString() }
    }
}
