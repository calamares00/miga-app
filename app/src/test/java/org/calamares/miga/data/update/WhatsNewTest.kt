package org.calamares.miga.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WhatsNewTest {

    private val notes = mapOf(
        262 to "Novedades de la versión 1.1.4:\n• Widget arreglado.",
        263 to "Novedades de la versión 1.1.5:\n• Lista por widget.\n• Iconos nuevos.",
        264 to "Novedades de la versión 1.1.6:\n• Bloqueo más seguro."
    )

    @Test
    fun `every version since the last one seen, without their version line`() {
        assertEquals(
            listOf("Lista por widget.", "Iconos nuevos.", "Bloqueo más seguro."),
            WhatsNew.entriesSince(262, 264, notes::get)
        )
    }

    @Test
    fun `nothing on a fresh install, the same version or without notes`() {
        assertNull(WhatsNew.entriesSince(0, 264, notes::get))
        assertNull(WhatsNew.entriesSince(264, 264, notes::get))
        assertNull(WhatsNew.entriesSince(264, 265, notes::get))
    }
}
