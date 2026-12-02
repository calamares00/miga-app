package org.calamares.miga.data.update

import org.junit.Assert.assertEquals
import org.junit.Test

class AppChannelTest {

    @Test
    fun `a version newer than the latest stable one is a beta`() {
        assertEquals(AppChannel.Label("1.1.10", beta = true), AppChannel.label("1.1.10", "1.1.9"))
        assertEquals(AppChannel.Label("1.1.10", beta = true), AppChannel.label("1.1.10", "1.1.2"))
    }

    @Test
    fun `the stable version itself, or an unknown one, is not marked`() {
        assertEquals(AppChannel.Label("1.1.9", beta = false), AppChannel.label("1.1.9", "1.1.9"))
        assertEquals(AppChannel.Label("1.1.9", beta = false), AppChannel.label("1.1.9", null))
        assertEquals(AppChannel.Label("1.1.9", beta = false), AppChannel.label("v1.1.9", "1.1.10"))
    }
}
