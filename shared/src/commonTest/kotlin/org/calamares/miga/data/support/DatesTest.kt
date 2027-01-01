package org.calamares.miga.data.support

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DatesTest {
    @Test
    fun `reads the dates websites write`() {
        val expected = 1_777_622_400_000L // 2026-05-01 08:00 UTC
        listOf(
            "Fri, 01 May 2026 08:00:00 GMT", "Fri, 1 May 2026 10:00:00 +0200", "2026-05-01T08:00:00Z",
            "2026-05-01T10:00:00+02:00", "2026-05-01T08:00Z", "2026-05-01T08:00:00.000Z"
        ).forEach { assertEquals(expected, millisOfWebDate(it), it) }
        assertNull(millisOfWebDate("yesterday"))
        assertNull(millisOfWebDate(""))
        assertNull(millisOfIsoDate("2026-05-01T08:00:00"))
    }
}
