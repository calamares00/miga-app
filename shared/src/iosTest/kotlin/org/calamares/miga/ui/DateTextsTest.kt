package org.calamares.miga.ui

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.calamares.miga.L10n
import org.calamares.miga.PluralId
import org.calamares.miga.TextId
import org.calamares.miga.TextSource
import org.calamares.miga.nowMillis
import org.calamares.miga.ui.common.daysAgo
import org.calamares.miga.ui.common.mediumDate
import org.calamares.miga.ui.common.shortDate
import org.calamares.miga.ui.common.timeAgo

/** The dates iPhone writes, in the app's language whatever the phone's is. */
class DateTextsTest {
    private val day = 86_400_000L

    @BeforeTest
    fun spanish() {
        L10n.source = object : TextSource {
            override val language = "es"
            override fun text(id: TextId, args: Array<out Any?>) = ""
            override fun plural(id: PluralId, count: Int, args: Array<out Any?>) = ""
        }
    }

    @AfterTest
    fun reset() {
        L10n.source = null
    }

    @Test
    fun aDateHasItsDayMonthAndYear() {
        val text = mediumDate(1_521_417_600_000, utc = true) // 2018-03-19T00:00Z
        assertTrue("19" in text && "mar" in text.lowercase() && "2018" in text, text)
    }

    @Test
    fun theYearIsLeftOutOfThisYearsDates() {
        assertTrue("2018" in shortDate(1_521_460_800_000), shortDate(1_521_460_800_000))
        val today = shortDate(nowMillis())
        assertTrue(today.none { it.isDigit() } || Regex("\\d{4}").find(today) == null, today)
    }

    @Test
    fun recentDatesAreRelative() {
        assertEquals("hoy", daysAgo(nowMillis()))
        assertEquals("ayer", daysAgo(nowMillis() - day))
        assertTrue("5" in timeAgo(nowMillis() - 5 * 60_000), timeAgo(nowMillis() - 5 * 60_000))
    }
}
