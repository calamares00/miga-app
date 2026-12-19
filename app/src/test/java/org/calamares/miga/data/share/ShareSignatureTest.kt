package org.calamares.miga.data.share

import org.junit.Assert.assertEquals
import org.junit.Test

class ShareSignatureTest {

    @Test
    fun playLinkCarriesTheReferrer() {
        assertEquals(
            "https://play.google.com/store/apps/details?id=org.calamares.miga&referrer=utm_source%3Dshare%26utm_medium%3Drecipe",
            ShareSignature.link("recipe", flavor = "play")
        )
    }

    @Test
    fun fdroidLinksToTheWebsite() {
        assertEquals("https://miga.calamares.org", ShareSignature.link("list", flavor = "fdroid"))
    }
}
