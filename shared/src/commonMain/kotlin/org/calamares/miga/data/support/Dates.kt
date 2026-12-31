package org.calamares.miga.data.support

import kotlinx.datetime.format.DateTimeComponents
import kotlinx.datetime.format.DateTimeFormat

/** Milliseconds of a date as websites write it: "2026-05-01T10:00:00+02:00" or "Fri, 1 May 2026 10:00:00 GMT"; null for anything else. */
fun millisOfWebDate(text: String): Long? = millis(text, DateTimeComponents.Formats.RFC_1123) ?: millisOfIsoDate(text)

/** Milliseconds of "2026-05-01T10:00:00+02:00" or "2026-05-01T10:00Z"; null for anything else. */
fun millisOfIsoDate(text: String): Long? =
    millis(NO_SECONDS.replace(text, "$0:00"), DateTimeComponents.Formats.ISO_DATE_TIME_OFFSET)

/** The time of a date written without its seconds, which the format asks for. */
private val NO_SECONDS = Regex("""T\d\d:\d\d(?=[Zz+-])""")

private fun millis(text: String, format: DateTimeFormat<DateTimeComponents>): Long? =
    runCatching { format.parse(text).toInstantUsingOffset().toEpochMilliseconds() }.getOrNull()
