package org.calamares.miga.ui.common

import platform.Foundation.NSByteCountFormatter
import platform.Foundation.NSByteCountFormatterCountStyleFile
import platform.Foundation.NSNumber
import platform.Foundation.NSNumberFormatter
import platform.Foundation.NSNumberFormatterDecimalStyle

actual fun fileSize(bytes: Long): String =
    NSByteCountFormatter.stringFromByteCount(bytes, NSByteCountFormatterCountStyleFile)

actual fun decimalText(value: Double, decimals: Int): String = number(value, decimals, grouped = false)

actual fun wholeNumberText(value: Long): String = number(value.toDouble(), decimals = 0, grouped = true)

private fun number(value: Double, decimals: Int, grouped: Boolean): String = NSNumberFormatter().apply {
    numberStyle = NSNumberFormatterDecimalStyle
    locale = appLocale()
    minimumFractionDigits = decimals.toULong()
    maximumFractionDigits = decimals.toULong()
    usesGroupingSeparator = grouped
}.stringFromNumber(NSNumber(double = value)) ?: value.toString()
