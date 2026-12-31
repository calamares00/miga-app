package java.time

import java.util.Locale
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterMediumStyle
import platform.Foundation.NSTimeZone
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.localTimeZone
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.timeZoneForSecondsFromGMT

// The few java.time classes the shared code imports, over Foundation. Moving the code for good
// means kotlinx-datetime instead.

open class ZoneId internal constructor(internal val ns: NSTimeZone) {
    companion object {
        fun systemDefault() = ZoneId(NSTimeZone.localTimeZone)
    }
}

object ZoneOffset {
    val UTC = ZoneId(NSTimeZone.timeZoneForSecondsFromGMT(0))
}

class ZonedDateTime internal constructor(internal val millis: Long, internal val zone: ZoneId)

class Instant private constructor(private val millis: Long) {
    fun atZone(zone: ZoneId) = ZonedDateTime(millis, zone)

    companion object {
        fun ofEpochMilli(millis: Long) = Instant(millis)
    }
}

class LocalDate private constructor(private val day: Long) {
    fun toEpochDay(): Long = day

    companion object {
        fun now(): LocalDate {
            val now = NSDate()
            val local = now.timeIntervalSince1970.toLong() + NSTimeZone.localTimeZone.secondsFromGMTForDate(now)
            return LocalDate(local.floorDiv(86_400L))
        }
    }
}

internal fun mediumDate(date: ZonedDateTime, locale: Locale): String = NSDateFormatter().run {
    dateStyle = NSDateFormatterMediumStyle
    timeZone = date.zone.ns
    this.locale = locale.ns
    stringFromDate(NSDate.dateWithTimeIntervalSince1970(date.millis / 1000.0))
}
