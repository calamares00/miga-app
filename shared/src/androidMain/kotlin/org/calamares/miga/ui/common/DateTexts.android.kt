package org.calamares.miga.ui.common

import android.text.format.DateUtils
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import org.calamares.miga.L10n
import org.calamares.miga.data.local.AppContext

actual fun mediumDate(millis: Long, utc: Boolean): String = date(millis, FormatStyle.MEDIUM, if (utc) ZoneOffset.UTC else ZoneId.systemDefault())

actual fun longDate(millis: Long): String = date(millis, FormatStyle.LONG, ZoneId.systemDefault())

private fun date(millis: Long, style: FormatStyle, zone: ZoneId): String =
    DateTimeFormatter.ofLocalizedDate(style).withLocale(appLocale()).format(Instant.ofEpochMilli(millis).atZone(zone))

actual fun daysAgo(millis: Long): String =
    DateUtils.getRelativeTimeSpanString(millis, System.currentTimeMillis(), DateUtils.DAY_IN_MILLIS).toString()

actual fun timeAgo(millis: Long): String =
    DateUtils.getRelativeTimeSpanString(millis, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()

actual fun shortDate(millis: Long): String =
    DateUtils.formatDateTime(AppContext.app, millis, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)

/** The phone's own (Spanish of Mexico...) while it speaks the app's language, which can be another. */
internal fun appLocale(): Locale = Locale.getDefault().takeIf { it.language == L10n.language } ?: Locale.forLanguageTag(L10n.language)
