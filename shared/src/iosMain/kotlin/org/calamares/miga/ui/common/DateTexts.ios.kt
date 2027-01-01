package org.calamares.miga.ui.common

import org.calamares.miga.L10n
import org.calamares.miga.nowMillis
import org.calamares.miga.systemCountry
import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarUnitDay
import platform.Foundation.NSCalendarUnitYear
import platform.Foundation.NSDate
import platform.Foundation.NSDateComponents
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterLongStyle
import platform.Foundation.NSDateFormatterMediumStyle
import platform.Foundation.NSDateFormatterNoStyle
import platform.Foundation.NSLocale
import platform.Foundation.NSRelativeDateTimeFormatter
import platform.Foundation.NSRelativeDateTimeFormatterStyleNamed
import platform.Foundation.NSTimeZone
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.timeZoneForSecondsFromGMT

actual fun mediumDate(millis: Long, utc: Boolean): String = NSDateFormatter().apply {
    locale = appLocale()
    dateStyle = NSDateFormatterMediumStyle
    timeStyle = NSDateFormatterNoStyle
    if (utc) timeZone = NSTimeZone.timeZoneForSecondsFromGMT(0)
}.stringFromDate(date(millis))

actual fun longDate(millis: Long): String = NSDateFormatter().apply {
    locale = appLocale()
    dateStyle = NSDateFormatterLongStyle
    timeStyle = NSDateFormatterNoStyle
}.stringFromDate(date(millis))

actual fun daysAgo(millis: Long): String {
    val calendar = NSCalendar.currentCalendar
    val days = calendar.components(NSCalendarUnitDay, calendar.startOfDayForDate(date(nowMillis())), calendar.startOfDayForDate(date(millis)), 0u).day
    // The relative formatter calls today "now".
    if (days == 0L) {
        return NSDateFormatter().apply {
            locale = appLocale()
            dateStyle = NSDateFormatterMediumStyle
            timeStyle = NSDateFormatterNoStyle
            doesRelativeDateFormatting = true
        }.stringFromDate(date(millis))
    }
    return relative().localizedStringFromDateComponents(NSDateComponents().apply { day = days })
}

actual fun timeAgo(millis: Long): String {
    val seconds = (millis - nowMillis()) / 1000
    // "now" for the last minute, as Android's shortest is minutes.
    return relative().localizedStringFromTimeInterval(if (seconds in -59L..59L) 0.0 else seconds.toDouble())
}

actual fun shortDate(millis: Long): String {
    val calendar = NSCalendar.currentCalendar
    val thisYear = calendar.component(NSCalendarUnitYear, date(millis)) == calendar.component(NSCalendarUnitYear, date(nowMillis()))
    return NSDateFormatter().apply {
        locale = appLocale()
        setLocalizedDateFormatFromTemplate(if (thisYear) "dMMM" else "dMMMy")
    }.stringFromDate(date(millis))
}

private fun relative() = NSRelativeDateTimeFormatter().apply {
    locale = appLocale()
    dateTimeStyle = NSRelativeDateTimeFormatterStyleNamed
}

private fun date(millis: Long): NSDate = NSDate.dateWithTimeIntervalSince1970(millis / 1000.0)

/** The app's language with the phone's country, which decides the order of day and month. */
internal fun appLocale() = NSLocale(listOfNotNull(L10n.language, systemCountry()).joinToString("_"))
