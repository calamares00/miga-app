package org.calamares.miga.data.support

// Regular expressions cannot tell emoji from letters on iPhone: Kotlin reads only the last 16 bits
// of a character there, so an egg (U+1F95A) is taken for a Chinese letter (U+F95A).

/** Whether the character at [index], or the pair it is half of, is a letter or a number ("ñ", "½"), not a symbol or an emoji. */
fun CharSequence.isLetterOrNumberAt(index: Int): Boolean {
    val char = this[index]
    val first = if (char.isLowSurrogate()) getOrNull(index - 1) ?: return false else char
    return when {
        // Symbols and emoji are from U+1F000 to U+1FBFF; the other pairs are letters, such as the bold ones of some posts.
        first.isHighSurrogate() -> first !in '\uD83C'..'\uD83E'
        else -> char.isLetterOrDigit() || char.category == CharCategory.OTHER_NUMBER || char.category == CharCategory.LETTER_NUMBER
    }
}

/** The text from its first letter, number or character of [keep]. */
fun String.trimSymbolsStart(keep: String = ""): String =
    substring(indices.firstOrNull { this[it] in keep || isLetterOrNumberAt(it) } ?: length)

/** The text up to its last letter, number or character of [keep]. */
fun String.trimSymbolsEnd(keep: String = ""): String =
    substring(0, (indices.lastOrNull { this[it] in keep || isLetterOrNumberAt(it) } ?: -1) + 1)

/** The text with one space in place of each run of symbols, emoji and spaces. */
fun String.symbolsToSpaces(): String =
    indices.joinToString("") { if (isLetterOrNumberAt(it)) this[it].toString() else " " }.replace(Regex(" +"), " ")
