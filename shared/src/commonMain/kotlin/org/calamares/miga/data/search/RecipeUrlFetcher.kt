package org.calamares.miga.data.search

import org.calamares.miga.data.io.send
import org.calamares.miga.data.io.resolveAgainst
import org.calamares.miga.data.io.decodeText
import org.calamares.miga.data.io.WebAddress
import org.calamares.miga.data.io.HttpStatus
import org.calamares.miga.data.io.HttpRequest
import org.calamares.miga.L10n
import org.calamares.miga.R
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive

private const val TIMEOUT_MILLIS = 15000
private const val MAX_PAGE_TEXT_CHARS = 20000
private const val MAX_PAGE_BYTES = 3L * 1024 * 1024
private const val MAX_REDIRECTS = 5
private const val MAX_IMAGE_BYTES = 12L * 1024 * 1024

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
    suspend fun fetchImage(url: String): ByteArray? = try {
        val response = send(HttpRequest(url, headers = mapOf("User-Agent" to USER_AGENT), connectTimeoutMillis = TIMEOUT_MILLIS, maxBytes = MAX_IMAGE_BYTES))
        response.bytes.takeIf { response.code == HttpStatus.OK && response.contentType?.startsWith("image/") != false }
    } catch (_: Exception) {
        coroutineContext.ensureActive()
        null
    }

    /** How Miga presents itself to websites. */
    const val USER_AGENT = "Mozilla/5.0 (Android) Miga-Recipe-App"

    /**
     * The same without "Android", for YouTube: with it, YouTube sends phones to a page that says
     * the browser is not supported.
     */
    const val PLAIN_USER_AGENT = "Miga-Recipe-App/1.0"

    /** Downloads [url] (following redirects) and returns its HTML. */
    suspend fun fetchPage(url: String, userAgent: String = USER_AGENT): PageFetchResult = try {
        followed(url.trim(), userAgent)
    } catch (e: Exception) {
        coroutineContext.ensureActive()
        PageFetchResult.Error(e.message ?: e::class.simpleName ?: L10n.str(R.string.couldnt_download_page))
    }

    private suspend fun followed(url: String, userAgent: String): PageFetchResult {
        var target = url
        for (attempt in 0..MAX_REDIRECTS) {
            if (WebAddress.of(target)?.scheme.let { it != null && it != "http" && it != "https" }) break
            // Redirects between http and https, which send() does not follow, are common in old
            // pages, so all are followed here. The recipe is near the top of a page: cutting it is fine.
            val response = send(
                HttpRequest(
                    target, headers = mapOf("User-Agent" to userAgent), connectTimeoutMillis = TIMEOUT_MILLIS,
                    maxBytes = MAX_PAGE_BYTES, cutAtMaxBytes = true, followRedirects = false
                )
            )
            val location = response.location
            if (response.code in 300..399 && location != null) {
                target = resolveAgainst(target, location)
                continue
            }
            return if (response.code == HttpStatus.OK) PageFetchResult.Success(textOf(response.contentType, response.bytes), target)
            else PageFetchResult.Error(L10n.str(R.string.page_responded_code_x, response.code))
        }
        return PageFetchResult.Error(L10n.str(R.string.couldnt_download_page))
    }

    /** The page as text, in the charset of its Content-Type header or <meta charset> tag; UTF-8 when neither is valid. */
    internal fun textOf(contentType: String?, bytes: ByteArray): String {
        val name = contentType?.let { CHARSET_PATTERN.find(it)?.groupValues?.get(1) }
            ?: CHARSET_PATTERN.find(bytes.decodeToString(0, minOf(bytes.size, 2048)))?.groupValues?.get(1)
        return name?.let { decodeText(bytes, it) } ?: bytes.decodeToString()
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

    fun decodeEntities(text: String): String = ENTITY_PATTERN.replace(text) { match ->
        val entity = match.groupValues[1]
        val codePoint = when {
            entity.startsWith("#x", ignoreCase = true) -> entity.drop(2).toIntOrNull(16)
            entity.startsWith("#") -> entity.drop(1).toIntOrNull()
            else -> NAMED_ENTITIES[entity]
        }
        codePoint?.let(::textOfCodePoint) ?: match.value
    }

    /** The character of a Unicode number, in two parts from U+10000 on; null when there is none. */
    private fun textOfCodePoint(codePoint: Int): String? = when (codePoint) {
        in 0..0xFFFF -> codePoint.toChar().toString()
        in 0x10000..0x10FFFF -> charArrayOf(
            (0xD800 + ((codePoint - 0x10000) shr 10)).toChar(), (0xDC00 + ((codePoint - 0x10000) and 0x3FF)).toChar()
        ).concatToString()
        else -> null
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
