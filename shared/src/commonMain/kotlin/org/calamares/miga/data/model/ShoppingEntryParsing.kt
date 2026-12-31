package org.calamares.miga.data.model

data class ParsedShoppingEntry(val name: String, val quantity: Double?, val unit: String?)

/**
 * Parses free text that was typed, pasted or dictated ("2 kg tomatoes, milk; 3 eggs") into shopping
 * list entries. It splits the text into items and detects a leading quantity and unit in each one.
 * Shopping entries ([parse]) are also tidied so the list reads the same however they were written:
 * see [tidy]. Pure logic, so it can be unit tested.
 */
object ShoppingEntryParser {

    private val UNIT_ALIASES: Map<String, String> = mapOf(
        "kg" to "kg", "kgs" to "kg", "kilo" to "kg", "kilos" to "kg",
        "g" to "g", "gr" to "g", "grs" to "g", "gramo" to "g", "gramos" to "g",
        "l" to "l", "lt" to "l", "litro" to "l", "litros" to "l",
        "ml" to "ml", "cl" to "cl", "dl" to "dl",
        "ud" to "ud", "uds" to "ud", "unidad" to "ud", "unidades" to "ud",
        "lata" to "lata", "latas" to "lata",
        "bote" to "bote", "botes" to "bote",
        "paquete" to "paquete", "paquetes" to "paquete",
        "bolsa" to "bolsa", "bolsas" to "bolsa",
        "botella" to "botella", "botellas" to "botella",
        "caja" to "caja", "cajas" to "caja",
        "docena" to "docena", "docenas" to "docena",
        "bandeja" to "bandeja", "bandejas" to "bandeja",
        "tarro" to "tarro", "tarros" to "tarro",
        "barra" to "barra", "barras" to "barra",
        "manojo" to "manojo", "manojos" to "manojo",
        "sobre" to "sobre", "sobres" to "sobre",
        "brik" to "brik", "briks" to "brik",
        "pack" to "pack", "packs" to "pack",
        "loncha" to "loncha", "lonchas" to "loncha",
        "cucharada" to "cucharada", "cucharadas" to "cucharada",
        "cucharadita" to "cucharadita", "cucharaditas" to "cucharadita",
        // Recipe blogs: "cs" (cuchara sopera), "cda", "cp" (cuchara de postre), "cdta" / "cdita" (cucharadita).
        "cs" to "cucharada", "cda" to "cucharada", "cdas" to "cucharada", "cp" to "cucharadita",
        "cdta" to "cucharadita", "cdtas" to "cucharadita", "cdita" to "cucharadita", "cditas" to "cucharadita",
        "taza" to "taza", "tazas" to "taza",
        // English
        "kilogram" to "kg", "kilograms" to "kg", "gram" to "g", "grams" to "g",
        "litre" to "l", "litres" to "l", "liter" to "l", "liters" to "l",
        "lb" to "lb", "lbs" to "lb", "pound" to "lb", "pounds" to "lb",
        "oz" to "oz", "ounce" to "oz", "ounces" to "oz",
        "can" to "can", "cans" to "can", "tin" to "tin", "tins" to "tin",
        "jar" to "jar", "jars" to "jar",
        "packet" to "pack", "packets" to "pack", "package" to "pack", "packages" to "pack",
        "bag" to "bag", "bags" to "bag",
        "bottle" to "bottle", "bottles" to "bottle",
        "box" to "box", "boxes" to "box",
        "dozen" to "dozen", "dozens" to "dozen",
        "tray" to "tray", "trays" to "tray",
        "bunch" to "bunch", "bunches" to "bunch",
        "carton" to "carton", "cartons" to "carton",
        "loaf" to "loaf", "loaves" to "loaf",
        "slice" to "slice", "slices" to "slice",
        "tbsp" to "tbsp", "tablespoon" to "tbsp", "tablespoons" to "tbsp",
        "tsp" to "tsp", "teaspoon" to "tsp", "teaspoons" to "tsp",
        "cup" to "cup", "cups" to "cup",
        "unit" to "unit", "units" to "unit", "piece" to "unit", "pieces" to "unit"
    )

    /**
     * Numbers written or spoken as words ("dos kilos de tomates", "a dozen eggs"). Only recognised
     * at the start of an entry.
     */
    private val WORD_NUMBERS: Map<String, Double> = mapOf(
        "un" to 1.0, "una" to 1.0, "uno" to 1.0, "dos" to 2.0, "tres" to 3.0, "cuatro" to 4.0, "cinco" to 5.0,
        "seis" to 6.0, "siete" to 7.0, "ocho" to 8.0, "nueve" to 9.0, "diez" to 10.0, "once" to 11.0, "doce" to 12.0,
        "medio" to 0.5, "media" to 0.5,
        "a" to 1.0, "an" to 1.0, "one" to 1.0, "two" to 2.0, "three" to 3.0, "four" to 4.0, "five" to 5.0,
        "six" to 6.0, "seven" to 7.0, "eight" to 8.0, "nine" to 9.0, "ten" to 10.0, "eleven" to 11.0,
        "twelve" to 12.0, "half" to 0.5
    )

    /** "huevos x12", "leche x 2", "leche 2x" is not taken (2x1 offers). */
    private val TRAILING_TIMES = Regex("""^(.*\S)\s+[x×]\s?(\d+(?:[.,]\d+)?)$""", RegexOption.IGNORE_CASE)

    /** "tomates 2 kg", "harina 500g", "leche 1,5 litros": a name, then a number and a unit. */
    private val TRAILING_UNIT = Regex("""^(.*\S)\s+(\d+(?:[.,]\d+)?|½|¼|¾)\s?(\p{L}+\.?)$""")

    private val NUMBER_PREFIX = Regex("""^(\d+/\d+|\d+(?:[.,]\d+)?|[½¼¾⅓⅔⅛⅜⅝⅞⅕])(\s*)(.*)$""")

    /** "3-4 huevos", "2 – 3 cs": a range is read as its first number. */
    private val RANGE = Regex("""^(\d+(?:[.,]\d+)?)\s*[-–]\s*\d+(?:[.,]\d+)?(?!\d)""")

    /** "~6 g": the approximate sign goes. */
    private val APPROXIMATE = Regex("""^[~≈]\s*""")

    /** Spaces that pages write between a number and its unit and that are not plain spaces. */
    private val ODD_SPACES = Regex("""[\u00A0\u2007\u202F]""")
    private val INVISIBLE = Regex("""[\u200B-\u200D\u2060\uFEFF]""")

    /** "1 kg y medio de col", "1 cp y ½ de canela": the half after the unit. */
    private val AND_A_HALF = Regex("""^(?:y\s+(?:medi[oa]\b|1/2(?!\d)|½)|and\s+a\s+half\b)\s*""", RegexOption.IGNORE_CASE)

    /**
     * A comma separates items unless it is a decimal separator ("1,5 kg"), i.e. it has a digit on
     * both sides.
     */
    private val SEPARATORS = Regex("""[\n;]+|,(?!\d)|(?<!\d),""")
    private val CONJUNCTION = Regex("""\s+(?:y|and)\s+""", RegexOption.IGNORE_CASE)

    /**
     * When [splitOnY] is true, items are also split on " y " / " and " ("milk and bread"). Useful
     * for dictation, risky for typed text.
     */
    fun parse(text: String, splitOnY: Boolean = false): List<ParsedShoppingEntry> {
        val chunks = text.split(SEPARATORS).flatMap { chunk ->
            if (splitOnY) chunk.split(CONJUNCTION) else listOf(chunk)
        }
        return chunks.map { clean(it) }.filter { it.isNotEmpty() }.map { tidy(parseShoppingEntry(it)) }
    }

    /**
     * The same item written in different ways ends up alike: "tomates 1 kilo", "un kilo de
     * tomates" and "kilo de tomates" are all 1 kg of "Tomates". The name starts with a capital
     * letter (the rest is kept, so "iPhone" style brands are only touched in their first letter),
     * 1000 g or more become kg and 1000 ml or more become l.
     */
    fun tidy(entry: ParsedShoppingEntry): ParsedShoppingEntry {
        var quantity = entry.quantity
        var unit = entry.unit
        when {
            quantity != null && unit == "g" && quantity >= 1000 -> { quantity /= 1000; unit = "kg" }
            quantity != null && unit == "ml" && quantity >= 1000 -> { quantity /= 1000; unit = "l" }
        }
        return ParsedShoppingEntry(capitalize(clean(stripLeadingDe(entry.name))), quantity, unit)
    }

    /** Capitalizes the first letter of a shopping item name ("leche" -> "Leche"). */
    fun capitalize(name: String): String =
        if (name.firstOrNull()?.isLowerCase() == true) name.substring(0, 1).uppercase() + name.substring(1) else name

    /** Collapses spaces and drops the full stop or other end punctuation dictation adds. */
    private fun clean(text: String): String = text.trim().replace(Regex("""\s+"""), " ").trimEnd('.', '!', '?', '¡', '¿', ':').trim()

    /**
     * One shopping entry: a leading quantity as in [parseLine], or the ways people say it in a
     * shop list: "dos tomates", "una lechuga" (the article is dropped), "kilo de tomates" and
     * "tomates 2 kg" / "leche x2".
     */
    private fun parseShoppingEntry(entry: String): ParsedShoppingEntry {
        val parsed = parseOne(entry)
        if (parsed.quantity != null) return parsed
        return parseTrailingQuantity(entry) ?: parseUnitWithoutNumber(entry) ?: parseWordNumberAlone(entry) ?: parsed
    }

    /** "tomates 2 kg", "leche 2 litros", "huevos x12", "leche x 2". */
    private fun parseTrailingQuantity(entry: String): ParsedShoppingEntry? {
        TRAILING_TIMES.matchEntire(entry)?.let { match ->
            val quantity = parseNumber(match.groupValues[2]) ?: return null
            return if (quantity > 0) ParsedShoppingEntry(match.groupValues[1].trim(), quantity, null) else null
        }
        val match = TRAILING_UNIT.matchEntire(entry) ?: return null
        val unit = UNIT_ALIASES[match.groupValues[3].lowercase().trimEnd('.')] ?: return null
        val quantity = parseNumber(match.groupValues[2]) ?: return null
        return if (quantity > 0) ParsedShoppingEntry(match.groupValues[1].trim(), quantity, unit) else null
    }

    /** "kilo de tomates", "docena de huevos": a unit and "de"/"of" means one of it. */
    private fun parseUnitWithoutNumber(entry: String): ParsedShoppingEntry? {
        val words = entry.split(' ', limit = 3)
        if (words.size < 3 || words[1].lowercase() !in setOf("de", "del", "of")) return null
        val unit = UNIT_ALIASES[words[0].lowercase().trimEnd('.')] ?: return null
        return ParsedShoppingEntry(words[2], 1.0, unit)
    }

    /**
     * "dos tomates" -> 2 tomates. "una lechuga" / "a lettuce" -> "lechuga": one of something is
     * the same as no quantity on a shopping list.
     */
    private fun parseWordNumberAlone(entry: String): ParsedShoppingEntry? {
        val words = entry.split(' ', limit = 2)
        if (words.size < 2) return null
        val quantity = WORD_NUMBERS[words[0].lowercase()] ?: return null
        return ParsedShoppingEntry(words[1], quantity.takeIf { it != 1.0 }, null)
    }

    /** One item already split from the rest: "200 g harina" -> 200, g, harina. */
    fun parseLine(entry: String): ParsedShoppingEntry =
        parseOne(entry.replace(INVISIBLE, "").replace(ODD_SPACES, " ").trim().replace(APPROXIMATE, "").replace(RANGE, "$1"))

    private fun parseOne(entry: String): ParsedShoppingEntry {
        val match = NUMBER_PREFIX.matchEntire(entry) ?: return parseWordNumber(entry)
        val quantity = parseNumber(match.groupValues[1]) ?: return ParsedShoppingEntry(entry, null, null)
        val attached = match.groupValues[2].isEmpty()
        val rest = match.groupValues[3].trim()
        if (rest.isEmpty()) return ParsedShoppingEntry(entry, null, null)

        val firstToken = rest.takeWhile { !it.isWhitespace() }
        var afterToken = rest.drop(firstToken.length).trim()
        val unit = UNIT_ALIASES[firstToken.lowercase().trimEnd('.')]
        var amount = quantity
        if (unit != null) AND_A_HALF.find(afterToken)?.let { half ->
            amount += 0.5
            afterToken = afterToken.substring(half.range.last + 1).trim()
        }
        return when {
            unit != null && afterToken.isNotEmpty() -> ParsedShoppingEntry(stripLeadingDe(afterToken), amount, unit)
            unit != null -> ParsedShoppingEntry(firstToken, quantity, null)
            // "7up", "2x1": a number glued to a word that is not a unit is part of the name.
            attached -> ParsedShoppingEntry(entry, null, null)
            // "1/3 de calabacín", "⅛ de col": a part of it.
            else -> ParsedShoppingEntry(stripLeadingDe(rest), quantity, null)
        }
    }

    /**
     * "dos kilos de tomates", "a dozen eggs": a number word followed by a known unit. Without a
     * unit the entry is left as is ("una lechuga" already reads fine).
     */
    private fun parseWordNumber(entry: String): ParsedShoppingEntry {
        val words = entry.trim().split(Regex("""\s+"""), limit = 3)
        if (words.size < 3) return ParsedShoppingEntry(entry, null, null)
        val quantity = WORD_NUMBERS[words[0].lowercase()] ?: return ParsedShoppingEntry(entry, null, null)
        val unit = UNIT_ALIASES[words[1].lowercase().trimEnd('.')] ?: return ParsedShoppingEntry(entry, null, null)
        return ParsedShoppingEntry(stripLeadingDe(words[2]), quantity, unit)
    }

    private fun stripLeadingDe(text: String): String {
        val lower = text.lowercase()
        val stripped = when {
            lower.startsWith("de ") -> text.drop(3)
            lower.startsWith("del ") -> text.drop(4)
            lower.startsWith("of ") -> text.drop(3)
            else -> text
        }.trim()
        return stripped.ifEmpty { text }
    }

    private fun parseNumber(raw: String): Double? = when {
        raw == "½" -> 0.5
        raw == "¼" -> 0.25
        raw == "¾" -> 0.75
        raw == "⅓" -> 1.0 / 3
        raw == "⅔" -> 2.0 / 3
        raw == "⅛" -> 0.125
        raw == "⅜" -> 0.375
        raw == "⅝" -> 0.625
        raw == "⅞" -> 0.875
        raw == "⅕" -> 0.2
        raw.contains('/') -> {
            val parts = raw.split('/')
            val numerator = parts[0].toDoubleOrNull()
            val denominator = parts[1].toDoubleOrNull()
            if (numerator != null && denominator != null && denominator != 0.0) numerator / denominator else null
        }
        else -> raw.replace(',', '.').toDoubleOrNull()
    }
}
