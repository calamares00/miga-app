package org.calamares.miga.ui.common

import android.text.format.Formatter
import java.text.NumberFormat
import org.calamares.miga.data.local.AppContext

actual fun fileSize(bytes: Long): String = Formatter.formatShortFileSize(AppContext.app, bytes)

actual fun decimalText(value: Double, decimals: Int): String = String.format(appLocale(), "%.${decimals}f", value)

actual fun wholeNumberText(value: Long): String = NumberFormat.getIntegerInstance(appLocale()).format(value)
