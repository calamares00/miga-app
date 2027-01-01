package org.calamares.miga.data.share

import kotlin.test.assertEquals
import kotlin.test.Test

class ShareSignatureTest {

    @Test
    fun playLinkCarriesTheReferrer() {
        assertEquals(
            "https://play.google.com/store/apps/details?id=org.calamares.miga&referrer=utm_source%3Dshare%26utm_medium%3Drecipe",
            ShareSignature.link("recipe", fromPlayStore = true)
        )
    }

    @Test
    fun fdroidLinksToTheWebsite() {
        assertEquals("https://miga.calamares.org", ShareSignature.link("list", fromPlayStore = false))
    }
}
