package org.calamares.miga.data.io

import org.calamares.miga.L10n
import org.calamares.miga.R

/** A failed connection or read. Java's own on Android, so code already catching that one still does. */
expect open class IOException(message: String?) : Exception

/** Thrown when an answer or a file holds more than the bytes allowed for it. */
class TooLargeException(val limitBytes: Long) : IOException(null) {
    val limitMegabytes: Long get() = limitBytes / (1024 * 1024)

    // Shown as is by the callers that report e.message (sync, catalogue, AI), so it is localized.
    override val message: String
        get() = runCatching { L10n.str(R.string.data_larger_than_x_mb, limitMegabytes) }.getOrDefault("More than $limitMegabytes MB")
}

/** An HTTP call. Redirects are followed, except between http and https. */
class HttpRequest(
    val url: String,
    val method: String = "GET",
    val headers: Map<String, String> = emptyMap(),
    val body: ByteArray? = null,
    /** Address of the file sent as the body, without loading it whole (see AppFiles). */
    val bodyFile: String? = null,
    /** Bytes of the body already gone, for a progress. Comes from another thread. */
    val onSent: (sent: Long) -> Unit = {},
    /** Address of the file a successful answer is written to as it arrives, instead of to [HttpResponse.bytes]. */
    val saveTo: String? = null,
    val connectTimeoutMillis: Int,
    /** Longest time without receiving anything. */
    val readTimeoutMillis: Int = connectTimeoutMillis,
    /** A longer answer fails with [TooLargeException] instead of filling the memory. */
    val maxBytes: Long,
    /** With true, a longer answer is cut at [maxBytes] instead of failing. */
    val cutAtMaxBytes: Boolean = false,
    /** With false, a redirect is the answer itself, with where it leads in [HttpResponse.location]. */
    val followRedirects: Boolean = true
)

/** Status code and content of an answer, also when it is an error. */
class HttpResponse(val code: Int, val bytes: ByteArray, header: (String) -> String? = { null }) {
    val isSuccessful: Boolean get() = code in 200..299

    /** Sent by some APIs with a 429. */
    val retryAfter: String? = header("Retry-After")
    val contentType: String? = header("Content-Type")
    val location: String? = header("Location")

    /** The content as UTF-8 text. */
    val body: String by lazy { bytes.decodeToString() }
}

/** The status codes the app tells apart. */
object HttpStatus {
    const val OK = 200
    const val CREATED = 201
    const val NO_CONTENT = 204
    const val UNAUTHORIZED = 401
    const val NOT_FOUND = 404
    const val BAD_METHOD = 405
    const val CONFLICT = 409
}

/**
 * Sends [request] without blocking the caller's thread. Cancelling the coroutine closes the
 * connection at once, instead of waiting for the server up to the timeout. Network failures are
 * thrown as [IOException].
 */
expect suspend fun send(request: HttpRequest): HttpResponse

/** [bytes] as text in the character set of that name ("iso-8859-1"); null when the system does not know it. */
expect fun decodeText(bytes: ByteArray, charset: String): String?

/** Percent-encoding for a query value or a path segment; spaces as %20. */
fun urlEncode(value: String): String = buildString {
    value.encodeToByteArray().forEach { byte ->
        val char = (byte.toInt() and 0xFF).toChar()
        if (char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9' || char in "-_.*") append(char)
        else append('%').append(byte.toHexString(HexFormat.UpperCase))
    }
}

/** The text [urlEncode] was given. A "%" that is not followed by two digits stays as it is. */
fun urlDecode(value: String): String =
    Regex("(?:%[0-9A-Fa-f]{2})+").replace(value) { it.value.replace("%", "").hexToByteArray().decodeToString() }

/**
 * The address [ref] stands for inside the page or file at [base]: itself when absolute, or the one
 * reached from it ("zips/pack.zip", "/covers/a.jpg", "../a.zip", "//cdn.example.org/a.jpg").
 */
fun resolveAgainst(base: String, ref: String): String {
    if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(ref)) return ref
    val scheme = base.substringBefore("://")
    if (ref.startsWith("//")) return "$scheme:$ref"
    val clean = base.substringBefore('#').substringBefore('?')
    val host = clean.substringAfter("://").substringBefore('/')
    val path = clean.substringAfter("://").removePrefix(host)
    if (ref.isEmpty()) return base
    if (ref.startsWith('?')) return "$scheme://$host$path$ref"
    if (ref.startsWith('#')) return base.substringBefore('#') + ref
    val refPath = ref.takeWhile { it != '?' && it != '#' }
    val folders = if (refPath.startsWith('/')) emptyList() else path.split('/').drop(1).dropLast(1)
    val steps = refPath.removePrefix("/").split('/')
    val reached = folders.toMutableList()
    steps.forEach { if (it == "..") reached.removeLastOrNull() else if (it != ".") reached += it }
    if (steps.last() == ".." || steps.last() == ".") reached += ""
    return "$scheme://$host/" + reached.joinToString("/") + ref.removePrefix(refPath)
}
