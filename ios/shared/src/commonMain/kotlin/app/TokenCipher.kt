package org.calamares.miga.data.local

/** Server tokens belong in the iPhone's Keychain; there is no sync in this proof, so none is stored. */
object TokenCipher {
    fun encrypt(@Suppress("UNUSED_PARAMETER") plainText: String): String = error("Sync is not ported yet")
    fun decrypt(@Suppress("UNUSED_PARAMETER") encoded: String): String? = null
}
