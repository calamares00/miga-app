package org.calamares.miga.data.model

import kotlin.math.roundToLong
import org.calamares.miga.R
import org.calamares.miga.L10n
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Formats an ingredient as "quantity unit name", scaled by [scale]. Shared by the recipe screens,
 * text and PDF export and the shopping list.
 *
 * The unit agrees with the quantity shown ("1 taza", "3 tazas", see [UnitInflection]). Spanish
 * joins unit and name with "de" ("2 tazas de harina") but only when there is a unit ("3 huevos",
 * not "3 de huevos"); English needs no connector ("2 cups flour").
 */
fun formatIngredientText(
    name: String,
    quantity: Double?,
    unit: String?,
    scale: Double = 1.0,
    language: String = L10n.language,
    /** "½" and "1,2" instead of "0.5" and "1.2", for reading in the app (not for exported text). */
    forReading: Boolean = false
): String {
    val quantityPart = quantity?.let { if (forReading) readableQuantity(it * scale, language, unit) else formatQuantity(it * scale) } ?: return name
    if (unit.isNullOrBlank()) return "$quantityPart $name"
    val connector = if (language == "es") " de " else " "
    return "$quantityPart ${UnitInflection.inflect(unit, quantity * scale, language)}$connector$name"
}

private val QUARTERS = listOf(0.25 to "¼", 0.5 to "½", 0.75 to "¾")

/** Measuring cups and spoons also come in thirds and eighths. */
private val THIRDS_AND_EIGHTHS =
    listOf(1.0 / 3 to "⅓", 2.0 / 3 to "⅔", 0.125 to "⅛", 0.375 to "⅜", 0.625 to "⅝", 0.875 to "⅞")

/** Units read on a scale or a ruler, where "1,33 kg" is clearer than "1⅓ kg". */
private val METRIC_UNITS = setOf("g", "gr", "kg", "mg", "ml", "cl", "dl", "l", "mm", "cm")

/** Recipes store thirds and eighths rounded in several ways: 0.33 or 0.333, 0.66 or 0.67, 0.13 or 0.125. */
private const val FRACTION_TOLERANCE = 0.007

/**
 * An amount as people write it in a recipe: halves and quarters as fractions ("½", "1½"), and also
 * thirds and eighths ("⅓", "⅛") unless [unit] is metric. Other decimals use the language's
 * separator ("1,2" in Spanish).
 */
fun readableQuantity(value: Double, language: String = L10n.language, unit: String? = null): String {
    val hundredths = (value * 100).roundToLong()
    QUARTERS.firstOrNull { (part, _) -> (part * 100).roundToLong() == hundredths % 100 }
        ?.let { (_, fraction) -> return withFraction(hundredths / 100, fraction) }
    if (unit?.trim()?.trimEnd('.')?.lowercase() !in METRIC_UNITS) {
        val whole = value.toLong()
        THIRDS_AND_EIGHTHS.firstOrNull { (part, _) -> abs(value - whole - part) < FRACTION_TOLERANCE }
            ?.let { (_, fraction) -> return withFraction(whole, fraction) }
    }
    val plain = formatQuantity(value)
    return if (language == "es") plain.replace('.', ',') else plain
}

private fun withFraction(whole: Long, fraction: String) = if (whole == 0L) fraction else "$whole$fraction"

/**
 * Rounds to two decimals and drops trailing zeros: 2.0 -> "2", 2.50 -> "2.5", 0.333 -> "0.33". A
 * positive amount too small for two decimals keeps two significant digits (0.004 -> "0.004")
 * instead of showing "0", which happened when scaling a big recipe down to a few servings.
 */
fun formatQuantity(value: Double): String {
    val rounded = (value * 100).roundToInt() / 100.0
    if (rounded == 0.0 && value > 0.0) {
        var decimals = 2
        var scaled = value * 100
        while (scaled < 10) {
            scaled *= 10
            decimals++
        }
        return "0." + scaled.roundToLong().toString().padStart(decimals, '0').trimEnd('0')
    }
    return if (rounded == rounded.toLong().toDouble()) {
        rounded.toLong().toString()
    } else {
        rounded.toString().trimEnd('0').trimEnd('.')
    }
}

/**
 * A time in minutes as people read it: "45 min", "1 h", "3 h 50 min". From 60 minutes on it goes to
 * hours. "h" and "min" are the same in Spanish and English, so no translation is needed.
 */
fun formatDuration(minutes: Int): String {
    val total = minutes.coerceAtLeast(0)
    val hours = total / 60
    val rest = total % 60
    return when {
        hours == 0 -> "$rest min"
        rest == 0 -> "$hours h"
        else -> "$hours h $rest min"
    }
}

/**
 * "200 g flour", with "(optional)" after it when the ingredient can be left out. [forReading] for
 * screens ("½", "1,2"), not for exported text.
 */
fun Ingredient.displayText(scale: Double = 1.0, forReading: Boolean = false): String =
    formatIngredientText(name, quantity, unit, scale, forReading = forReading) + if (optional) " " + L10n.str(R.string.ingredient_optional_suffix) else ""
