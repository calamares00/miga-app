package org.calamares.miga.data.review

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewPolicyTest {

    private val day = 24L * 60 * 60 * 1000
    private val now = 1_000 * day

    @Test
    fun asksAfterCookingTwiceAndSomeDays() {
        assertTrue(ReviewPolicy.shouldAsk(cooked = 2, installedAt = now - 3 * day, lastAskedAt = 0, now = now))
    }

    @Test
    fun waitsForMoreCookingAndDays() {
        assertFalse(ReviewPolicy.shouldAsk(cooked = 1, installedAt = now - 30 * day, lastAskedAt = 0, now = now))
        assertFalse(ReviewPolicy.shouldAsk(cooked = 5, installedAt = now - 2 * day, lastAskedAt = 0, now = now))
    }

    @Test
    fun asksAgainOnlyMonthsLater() {
        assertFalse(ReviewPolicy.shouldAsk(cooked = 9, installedAt = now - 300 * day, lastAskedAt = now - 100 * day, now = now))
        assertTrue(ReviewPolicy.shouldAsk(cooked = 9, installedAt = now - 300 * day, lastAskedAt = now - 120 * day, now = now))
    }
}
