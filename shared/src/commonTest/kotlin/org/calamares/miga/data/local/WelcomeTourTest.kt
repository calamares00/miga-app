package org.calamares.miga.data.local

import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test

/** Who sees the welcome tour when the app starts. */
class WelcomeTourTest {

    @Test
    fun `new installs and people who saw an older tour see it and once`() {
        assertFalse(welcomeTourDone(null, null), "first start")
        assertFalse(welcomeTourDone(true, null), "saw the tour before 1.0.49 (no version saved)")
        assertFalse(welcomeTourDone(true, WELCOME_TOUR_VERSION - 1), "saw an older version")
        assertTrue(welcomeTourDone(true, WELCOME_TOUR_VERSION), "saw this one")
        assertFalse(welcomeTourDone(false, WELCOME_TOUR_VERSION), "asked to see it again (Settings > Help)")
    }
}
