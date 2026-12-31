package org.calamares.miga.compat

import kotlin.math.floor
import platform.Foundation.NSDate
import platform.Foundation.timeIntervalSince1970

// What the shared code uses of the JVM without importing it. Moving the code for good means using
// kotlin.math, kotlin.time... instead, and this file goes away.

@Suppress("ConstPropertyName")
object Math {
    fun round(value: Double): Long = floor(value + 0.5).toLong()
    fun round(value: Float): Int = floor(value + 0.5f).toInt()
    fun floorMod(value: Long, by: Long): Long = value.mod(by)
    fun floorMod(value: Int, by: Int): Int = value.mod(by)
}

object Character {
    fun toChars(codePoint: Int): CharArray =
        if (codePoint < 0x10000) charArrayOf(codePoint.toChar())
        else (codePoint - 0x10000).let { charArrayOf((0xD800 + (it shr 10)).toChar(), (0xDC00 + (it and 0x3FF)).toChar()) }
}

object System {
    fun currentTimeMillis(): Long = (NSDate().timeIntervalSince1970 * 1000).toLong()
}

@Suppress("TestFunctionName")
fun String(chars: CharArray): String = chars.concatToString()

/** Classes are asked for as Class on Android and as KClass here. */
val <T : Any> kotlin.reflect.KClass<T>.java: kotlin.reflect.KClass<T> get() = this

fun <K, V : Any> MutableMap<K, V>.merge(key: K, value: V, combine: (V, V) -> V): V {
    val merged = this[key]?.let { combine(it, value) } ?: value
    this[key] = merged
    return merged
}

/** Only language-independent case changes are needed in Spanish and English. */
fun String.lowercase(@Suppress("UNUSED_PARAMETER") locale: java.util.Locale): String = lowercase()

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
    val formatter = platform.Foundation.NSNumberFormatter()
    formatter.minimumFractionDigits = decimals.toULong()
    formatter.maximumFractionDigits = decimals.toULong()
    formatter.minimumIntegerDigits = 1u
    formatter.usesGroupingSeparator = false
    formatter.locale = org.calamares.miga.AppLocale.locale().ns
    return formatter.stringFromNumber(platform.Foundation.NSNumber(double = value)) ?: value.toString()
}

fun String.format(vararg args: Any?): String = formatText(this, args.toList())
fun String.format(@Suppress("UNUSED_PARAMETER") locale: java.util.Locale, vararg args: Any?): String = formatText(this, args.toList())
