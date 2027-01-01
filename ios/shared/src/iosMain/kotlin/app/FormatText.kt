package org.calamares.miga

import platform.Foundation.NSLocale
import platform.Foundation.NSNumber
import platform.Foundation.NSNumberFormatter

/** Java's %s, %d, %1$s, %.1f and %02d, all the app's texts use. */
fun formatText(pattern: String, args: List<Any?>): String {
    var next = 0
    return PLACEHOLDER.replace(pattern) { match ->
        if (match.value == "%%") return@replace "%"
        val (position, flags, decimals, kind) = match.destructured
        val value = args.getOrNull(if (position.isEmpty()) next++ else position.toInt() - 1)
        when (kind) {
            "f" -> fixed((value as Number).toDouble(), decimals.ifEmpty { "6" }.toInt())
            "d" -> value.toString().let { if (flags.startsWith("0")) it.padStart(flags.toInt(), '0') else it }
            else -> value.toString()
        }
    }
}

private val PLACEHOLDER = Regex("%%|%(?:(\\d+)\\$)?(\\d*)(?:\\.(\\d+))?([sdf])")

private fun fixed(value: Double, decimals: Int): String {
    val formatter = NSNumberFormatter()
    formatter.minimumFractionDigits = decimals.toULong()
    formatter.maximumFractionDigits = decimals.toULong()
    formatter.minimumIntegerDigits = 1u
    formatter.usesGroupingSeparator = false
    formatter.locale = NSLocale(AppLocale.language)
    return formatter.stringFromNumber(NSNumber(double = value)) ?: value.toString()
}
