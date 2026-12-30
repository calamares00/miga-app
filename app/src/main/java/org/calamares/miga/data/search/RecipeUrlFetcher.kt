package org.calamares.miga.data.search

import org.calamares.miga.L10n
import org.calamares.miga.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.Charset
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive
import org.calamares.miga.data.support.AppDispatchers

private const val TIMEOUT_MILLIS = 15000
private const val MAX_PAGE_TEXT_CHARS = 20000
private const val MAX_PAGE_BYTES = 3 * 1024 * 1024
private const val MAX_REDIRECTS = 5
private const val MAX_IMAGE_BYTES = 12 * 1024 * 1024

/** A downloaded page: its HTML and the address it ended at, after redirects. */
sealed interface PageFetchResult {
    data class Success(val html: String, val url: String) : PageFetchResult
    data class Error(val reason: String) : PageFetchResult
}

sealed interface UrlFetchResult {
    data class Success(val text: String) : UrlFetchResult
    data class Error(val reason: String) : UrlFetchResult
}

/**
 * Downloads a web page and extracts its readable text (no tags, scripts or styles) for the AI to
 * extract the recipe from. The schema.org Recipe the page may carry is read by SchemaOrgRecipe,
 * which needs no AI; this text is for pages without it.
 */
object RecipeUrlFetcher {
    suspend fun fetchReadableText(url: String): UrlFetchResult = when (val page = fetchPage(url)) {
        is PageFetchResult.Success -> readableText(page.html)
        is PageFetchResult.Error -> UrlFetchResult.Error(page.reason)
    }

    /** The page's readable text for the AI, or an error when it has none. */
    fun readableText(html: String): UrlFetchResult {
        val text = extractReadableText(html)
        return if (text.isBlank()) UrlFetchResult.Error(L10n.str(R.string.couldnt_extract_text_page))
        else UrlFetchResult.Success(text.take(MAX_PAGE_TEXT_CHARS))
    }

    /** Downloads the photo at [url]; null when it is not an image or cannot be read. */
    suspend fun fetchImage(url: String): ByteArray? = withContext(AppDispatchers.io) {
        runCatching {
            val connection = URL(url).openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = TIMEOUT_MILLIS
                connection.readTimeout = TIMEOUT_MILLIS
                connection.setRequestProperty("User-Agent", USER_AGENT)
                if (connection.responseCode != HttpURLConnection.HTTP_OK) return@runCatching null
                if (connection.contentType?.startsWith("image/") == false) return@runCatching null
                connection.inputStream.use { readAtMost(it, MAX_IMAGE_BYTES) }
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }

    /**
     * Downloads [url] into [file] (a video, say), giving up past [maxBytes]. False when it fails;
     * the file may then be left half written.
     */
    suspend fun downloadToFile(url: String, file: File, maxBytes: Long): Boolean = withContext(AppDispatchers.io) {
        runCatching {
            val connection = URL(url).openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = TIMEOUT_MILLIS
                connection.readTimeout = TIMEOUT_MILLIS
                connection.setRequestProperty("User-Agent", USER_AGENT)
                if (connection.responseCode != HttpURLConnection.HTTP_OK) return@runCatching false
                if (connection.contentLengthLong > maxBytes) return@runCatching false
                var total = 0L
                connection.inputStream.use { input ->
                    file.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > maxBytes) return@runCatching false
                            output.write(buffer, 0, read)
                        }
                    }
                }
                total > 0
            } finally {
                connection.disconnect()
            }
        }.getOrDefault(false)
    }

    /** How Miga presents itself to websites. */
    const val USER_AGENT = "Mozilla/5.0 (Android) Miga-Recipe-App"

    /**
     * The same without "Android", for YouTube: with it, YouTube sends phones to a page that says
     * the browser is not supported.
     */
    const val PLAIN_USER_AGENT = "Miga-Recipe-App/1.0"

    /** Downloads [url] (following redirects) and returns its HTML. */
    suspend fun fetchPage(url: String, userAgent: String = USER_AGENT): PageFetchResult = withContext(AppDispatchers.io) {
        try {
            var target = URL(url.trim())
            for (attempt in 0..MAX_REDIRECTS) {
                if (target.protocol != "http" && target.protocol != "https") break
                val connection = target.openConnection() as HttpURLConnection
                connection.requestMethod = "GET"
                connection.connectTimeout = TIMEOUT_MILLIS
                connection.readTimeout = TIMEOUT_MILLIS
                // HttpURLConnection does not follow redirects between http and https, so they are
                // followed by hand.
                connection.instanceFollowRedirects = false
                connection.setRequestProperty("User-Agent", userAgent)
                try {
                    val responseCode = connection.responseCode
                    val location = connection.getHeaderField("Location")
                    if (responseCode in 300..399 && location != null) {
                        target = URL(target, location)
                        continue
                    }
                    if (responseCode != HttpURLConnection.HTTP_OK) {
                        return@withContext PageFetchResult.Error(L10n.str(R.string.page_responded_code_x, responseCode))
                    }
                    val bytes = connection.inputStream.use { readAtMost(it, MAX_PAGE_BYTES) }
                    return@withContext PageFetchResult.Success(String(bytes, charsetOf(connection.contentType, bytes)), target.toString())
                } finally {
                    connection.disconnect()
                }
            }
            PageFetchResult.Error(L10n.str(R.string.couldnt_download_page))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            coroutineContext.ensureActive()
            PageFetchResult.Error(e.message ?: e::class.simpleName ?: L10n.str(R.string.couldnt_download_page))
        }
    }

    /** Reads up to [limit] bytes; the recipe is near the top of a page, so truncating is fine. */
    private fun readAtMost(input: InputStream, limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (out.size() < limit) {
            val read = input.read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (read < 0) break
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    /** Charset from the Content-Type header or a <meta charset> tag; UTF-8 when neither is valid. */
    internal fun charsetOf(contentType: String?, bytes: ByteArray): Charset {
        val head = String(bytes, 0, minOf(bytes.size, 2048), Charsets.ISO_8859_1)
        val name = contentType?.let { CHARSET_PATTERN.find(it)?.groupValues?.get(1) }
            ?: CHARSET_PATTERN.find(head)?.groupValues?.get(1)
        return name?.let { runCatching { Charset.forName(it) }.getOrNull() } ?: Charsets.UTF_8
    }

    internal fun extractReadableText(html: String): String {
        // The page's own line breaks mean nothing; those of its blocks (paragraphs, list items) are
        // kept, so the model can tell one ingredient or step from the next.
        val withoutNoise = html
            .replace(Regex("(?is)<script.*?</script>"), " ")
            .replace(Regex("(?is)<style.*?</style>"), " ")
            .replace(Regex("(?is)<!--.*?-->"), " ")
        val withoutTags = withoutNoise
            .replace(Regex("\\s+"), " ")
            .replace(BLOCK_TAG, "\n")
            .replace(Regex("<[^>]+>"), " ")
        return decodeEntities(withoutTags).replace(Regex("[^\\S\\n]+"), " ").replace(Regex(" ?\\n[ \\n]*"), "\n").trim()
    }

    internal fun decodeEntities(text: String): String = ENTITY_PATTERN.replace(text) { match ->
        val entity = match.groupValues[1]
        val codePoint = when {
            entity.startsWith("#x", ignoreCase = true) -> entity.drop(2).toIntOrNull(16)
            entity.startsWith("#") -> entity.drop(1).toIntOrNull()
            else -> NAMED_ENTITIES[entity]
        }
        if (codePoint != null && Character.isValidCodePoint(codePoint)) String(Character.toChars(codePoint)) else match.value
    }

    /** Tags that start or end a line of the page. */
    private val BLOCK_TAG = Regex("(?i)</?(?:p|div|section|article|header|footer|h[1-6]|ul|ol|li|dl|dt|dd|table|tr|blockquote|figure|figcaption|br|hr)\\b[^>]*>")
    private val CHARSET_PATTERN = Regex("""charset\s*=\s*["']?([A-Za-z0-9_\-:.]+)""", RegexOption.IGNORE_CASE)
    private val ENTITY_PATTERN = Regex("""&(#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6}|[a-zA-Z][a-zA-Z0-9]{1,7});""")

    // Named entities that commonly appear in Spanish and English recipe pages.
    private val NAMED_ENTITIES = mapOf(
        "nbsp" to ' '.code, "amp" to '&'.code, "lt" to '<'.code, "gt" to '>'.code, "quot" to '"'.code,
        "apos" to '\''.code, "aacute" to 'á'.code, "eacute" to 'é'.code, "iacute" to 'í'.code,
        "oacute" to 'ó'.code, "uacute" to 'ú'.code, "Aacute" to 'Á'.code, "Eacute" to 'É'.code,
        "Iacute" to 'Í'.code, "Oacute" to 'Ó'.code, "Uacute" to 'Ú'.code, "ntilde" to 'ñ'.code,
        "Ntilde" to 'Ñ'.code, "uuml" to 'ü'.code, "Uuml" to 'Ü'.code, "iquest" to '¿'.code,
        "iexcl" to '¡'.code, "deg" to '°'.code, "frac12" to '½'.code, "frac14" to '¼'.code,
        "frac34" to '¾'.code, "ordm" to 'º'.code, "ordf" to 'ª'.code, "hellip" to '…'.code,
        "ndash" to '–'.code, "mdash" to '—'.code, "rsquo" to '’'.code, "lsquo" to '‘'.code,
        "rdquo" to '”'.code, "ldquo" to '“'.code, "laquo" to '«'.code, "raquo" to '»'.code,
        "middot" to '·'.code, "times" to '×'.code
    )
}
