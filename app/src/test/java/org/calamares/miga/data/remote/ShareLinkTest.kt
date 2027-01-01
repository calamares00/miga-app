package org.calamares.miga.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareLinkTest {

    @Test
    fun `keys are long, random and fit in a link fragment`() {
        val a = ShareLink.newKey()
        assertTrue(a.matches(Regex("[A-Za-z0-9_-]{43}")))
        assertNotEquals(a, ShareLink.newKey())
    }

    @Test
    fun `links are read back, and only those`() {
        val link = ShareLink("Ab12Cd34Ef56", ShareLink.newKey())
        assertEquals(link, ShareLink.parse(link.url))
        assertEquals(link, ShareLink.parse("miga://share/${link.id}#${link.key}"))
        assertNull(ShareLink.parse("https://miga-share.calamares.org/s/${link.id}"))
        assertNull(ShareLink.parse("https://example.com/s/${link.id}#${link.key}"))
        assertNull(ShareLink.parse(null))
    }
}
