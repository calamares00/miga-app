package android.text.format

import android.content.Context
import org.calamares.miga.AppLocale
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterMediumStyle
import platform.Foundation.dateWithTimeIntervalSince1970

object DateUtils {
    const val DAY_IN_MILLIS = 86_400_000L
    const val FORMAT_SHOW_DATE = 16
    const val FORMAT_ABBREV_MONTH = 65536

    /** "Today", "yesterday": the system's own words. */
    @Suppress("UNUSED_PARAMETER")
    fun getRelativeTimeSpanString(time: Long, now: Long, resolution: Long): CharSequence = format(time, relative = true)

    @Suppress("UNUSED_PARAMETER")
    fun formatDateTime(context: Context, time: Long, flags: Int): String = format(time, relative = false)

    private fun format(time: Long, relative: Boolean): String = NSDateFormatter().run {
        dateStyle = NSDateFormatterMediumStyle
        doesRelativeDateFormatting = relative
        locale = AppLocale.locale().ns
        stringFromDate(NSDate.dateWithTimeIntervalSince1970(time / 1000.0))
    }
}
