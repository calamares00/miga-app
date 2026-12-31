package java.math

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10

class MathContext(val precision: Int)

/** Only what the app does with it: [value] with a few significant digits, written without exponent. */
class BigDecimal(private val value: Double) {
    private var decimals = 0

    fun round(context: MathContext) = apply {
        decimals = if (value == 0.0) 0 else (context.precision - 1 - floor(log10(abs(value))).toInt()).coerceAtLeast(0)
    }
    fun stripTrailingZeros() = this
    fun toPlainString(): String {
        val text = org.calamares.miga.compat.formatText("%.${decimals}f", listOf(value)).replace(',', '.')
        return if ('.' in text) text.trimEnd('0').trimEnd('.') else text
    }
}
