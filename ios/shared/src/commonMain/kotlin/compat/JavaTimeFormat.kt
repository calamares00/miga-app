package java.time.format

import java.time.ZonedDateTime
import java.time.mediumDate
import java.util.Locale

enum class FormatStyle { MEDIUM }

class DateTimeFormatter private constructor(private val locale: Locale) {
    fun withLocale(locale: Locale) = DateTimeFormatter(locale)
    fun format(date: ZonedDateTime): String = mediumDate(date, locale)

    companion object {
        fun ofLocalizedDate(@Suppress("UNUSED_PARAMETER") style: FormatStyle) = DateTimeFormatter(Locale.getDefault())
    }
}
