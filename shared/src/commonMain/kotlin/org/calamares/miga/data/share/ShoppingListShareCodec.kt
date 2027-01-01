package org.calamares.miga.data.share

import org.calamares.miga.data.model.ParsedShoppingEntry
import org.calamares.miga.data.model.formatQuantity
import org.calamares.miga.data.io.deflate
import org.calamares.miga.data.io.inflate
import kotlin.io.encoding.Base64

/**
 * Serialises a shopping list as compact text ("quantity<TAB>unit<TAB>name" lines, deflated and
 * encoded as URL-safe base64) so it fits in a QR code, with no server or account. Pure logic.
 */
object ShoppingListShareCodec {

    const val PREFIX = "MIGA-LIST1:"
    private val BASE64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL)
    private const val MAX_ENTRIES = 500
    private const val MAX_DECOMPRESSED_BYTES = 64 * 1024

    /**
     * One item per line ("quantity<TAB>unit<TAB>name"). Also used by the legacy template format.
     */
    fun toLines(entries: List<ParsedShoppingEntry>): String = entries
        .filter { it.name.isNotBlank() }
        .take(MAX_ENTRIES)
        .joinToString("\n") { entry ->
            val quantity = entry.quantity?.let { formatQuantity(it) }.orEmpty()
            "$quantity\t${clean(entry.unit.orEmpty())}\t${clean(entry.name)}"
        }

    fun fromLines(text: String): List<ParsedShoppingEntry> =
        text.split("\n").take(MAX_ENTRIES).mapNotNull { line ->
            val parts = line.split("\t")
            if (parts.size != 3 || parts[2].isBlank()) return@mapNotNull null
            ParsedShoppingEntry(
                name = parts[2].trim(),
                quantity = parts[0].toDoubleOrNull(),
                unit = parts[1].trim().ifEmpty { null }
            )
        }

    fun encode(entries: List<ParsedShoppingEntry>): String {
        val text = toLines(entries)
        return PREFIX + BASE64.encode(deflate(text.encodeToByteArray()))
    }

    /** Returns null when [text] is not a valid Miga list (some other QR code, corrupt data...). */
    fun decode(text: String): List<ParsedShoppingEntry>? {
        if (!text.startsWith(PREFIX)) return null
        val compressed = try {
            BASE64.decode(text.removePrefix(PREFIX).trim())
        } catch (e: IllegalArgumentException) {
            return null
        }
        val bytes = inflate(compressed, MAX_DECOMPRESSED_BYTES) ?: return null
        return fromLines(bytes.decodeToString()).ifEmpty { null }
    }

    private fun clean(value: String) = value.replace('\t', ' ').replace('\n', ' ').trim()
}
