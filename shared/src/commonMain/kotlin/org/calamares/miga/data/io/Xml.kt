package org.calamares.miga.data.io

/** An element of an XML document. */
class XmlElement internal constructor(
    /** Its name without the prefix: "thumbnail" in "media:thumbnail". */
    val name: String,
    /** The address its prefix stands for; empty when it has none. */
    val namespace: String,
    private val attributes: Map<String, String>
) {
    val children = mutableListOf<XmlElement>()
    internal val content = StringBuilder()

    /** The text inside, that of its children included. */
    val text: String get() = content.toString()

    /** The value of an attribute; empty when it is missing. */
    fun attribute(name: String): String = attributes[name].orEmpty()

    fun child(name: String): XmlElement? = children.firstOrNull { it.name == name }

    /** The elements at any depth with this [name] (of [namespace], if given), in the order they are written. */
    fun descendants(name: String, namespace: String? = null): List<XmlElement> = children.flatMap { child ->
        listOfNotNull(child.takeIf { it.name == name && (namespace == null || it.namespace == namespace) }) + child.descendants(name, namespace)
    }
}

/**
 * Reads XML such as the feeds of websites, where neither Android's reader nor the iPhone's is at
 * hand for both. Strict, so a badly written feed is told from a good one; it skips document types.
 */
class XmlReader private constructor(private val text: String) {
    private class Malformed : Exception()

    private var at = 0

    private fun fail(): Nothing = throw Malformed()

    private fun skipPast(end: String): String {
        val found = text.indexOf(end, at)
        if (found < 0) fail()
        return text.substring(at, found).also { at = found + end.length }
    }

    private fun skipSpaces() {
        while (at < text.length && text[at].isWhitespace()) at++
    }

    private fun readName(): String {
        val start = at
        while (at < text.length && (text[at].isLetterOrDigit() || text[at] in ":_-.")) at++
        if (at == start) fail()
        return text.substring(start, at)
    }

    private fun decode(raw: String): String {
        if ('&' !in raw) return raw
        val out = StringBuilder()
        var from = 0
        while (true) {
            val start = raw.indexOf('&', from)
            if (start < 0) return out.append(raw, from, raw.length).toString()
            val end = raw.indexOf(';', start)
            if (end < 0) fail()
            out.append(raw, from, start)
            when (val entity = raw.substring(start + 1, end)) {
                "amp" -> out.append('&')
                "lt" -> out.append('<')
                "gt" -> out.append('>')
                "quot" -> out.append('"')
                "apos" -> out.append('\'')
                else -> out.append(characterOf(entity) ?: fail())
            }
            from = end + 1
        }
    }

    private fun characterOf(entity: String): String? {
        val code = when {
            entity.startsWith("#x") -> entity.drop(2).toIntOrNull(16)
            entity.startsWith("#") -> entity.drop(1).toIntOrNull()
            else -> null
        }
        return code?.let(::textOfCodePoint)
    }

    private fun readAttributes(): Map<String, String> {
        val attributes = LinkedHashMap<String, String>()
        while (true) {
            val before = at
            skipSpaces()
            if (at >= text.length) fail()
            if (text[at] == '>' || text[at] == '/') return attributes
            if (at == before) fail()
            val name = readName()
            skipSpaces()
            if (text.getOrNull(at) != '=') fail()
            at++
            skipSpaces()
            val quote = text.getOrNull(at)
            if (quote != '"' && quote != '\'') fail()
            at++
            val value = skipPast(quote.toString())
            if ('<' in value || attributes.put(name, decode(value)) != null) fail()
        }
    }

    private fun read(): XmlElement {
        if (text.startsWith("\uFEFF")) at = 1
        var root: XmlElement? = null
        val open = mutableListOf<Triple<XmlElement, String, Map<String, String>>>()
        while (at < text.length) {
            val next = text.indexOf('<', at).let { if (it < 0) text.length else it }
            val between = text.substring(at, next)
            if (open.isEmpty()) {
                if (between.isNotBlank()) fail()
            } else {
                val value = decode(between)
                open.forEach { it.first.content.append(value) }
            }
            at = next
            when {
                at >= text.length -> Unit
                text.startsWith("<!--", at) -> skipPast("-->")
                text.startsWith("<![CDATA[", at) -> {
                    at += "<![CDATA[".length
                    val value = skipPast("]]>")
                    if (open.isEmpty()) fail()
                    open.forEach { it.first.content.append(value) }
                }
                text.startsWith("<?", at) -> skipPast("?>")
                text.startsWith("<!DOCTYPE", at) -> {
                    val end = text.indexOf('>', at)
                    val rules = text.indexOf('[', at)
                    skipPast(if (rules in 0..<end) "]" else ">")
                    if (rules in 0..<end) skipPast(">")
                }
                text.startsWith("</", at) -> {
                    at += 2
                    val name = readName()
                    skipSpaces()
                    if (text.getOrNull(at++) != '>' || open.removeLastOrNull()?.second != name) fail()
                }
                else -> {
                    if (open.isEmpty() && root != null) fail()
                    at++
                    val name = readName()
                    val attributes = readAttributes()
                    val prefixes = open.lastOrNull()?.third.orEmpty() +
                        attributes.filterKeys { it == "xmlns" || it.startsWith("xmlns:") }.mapKeys { it.key.removePrefix("xmlns").removePrefix(":") }
                    val prefix = name.substringBefore(':', "")
                    val element = XmlElement(name.substringAfter(':'), prefixes[prefix] ?: if (prefix.isEmpty()) "" else fail(), attributes)
                    open.lastOrNull()?.first?.children?.add(element)
                    if (root == null) root = element
                    if (text[at] == '/') {
                        at++
                        if (text.getOrNull(at) != '>') fail()
                    } else {
                        open += Triple(element, name, prefixes)
                    }
                    at++
                }
            }
        }
        if (open.isNotEmpty()) fail()
        return root ?: fail()
    }

    companion object {
        /** The document's outer element; null when it is not well written. */
        fun parse(text: String): XmlElement? = try {
            XmlReader(text).read()
        } catch (_: Malformed) {
            null
        }
    }
}

/** The character of a Unicode number, in two parts from U+10000 on; null when there is none. */
internal fun textOfCodePoint(codePoint: Int): String? = when (codePoint) {
    in 0..0xFFFF -> codePoint.toChar().toString()
    in 0x10000..0x10FFFF -> charArrayOf(
        (0xD800 + ((codePoint - 0x10000) shr 10)).toChar(), (0xDC00 + ((codePoint - 0x10000) and 0x3FF)).toChar()
    ).concatToString()
    else -> null
}
