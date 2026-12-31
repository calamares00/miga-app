package org.calamares.miga.data.local

/**
 * Encrypts the sync access token (SyncConnectionEntity.accessToken) and the AI API keys (see
 * SettingsRepository) at rest, with a key that never leaves the phone: the encrypted value is
 * useless outside the device that created it.
 */
expect object TokenCipher {
    /** The encrypted text in Base64, to fit in one TEXT column. */
    fun encrypt(plainText: String): String

    /**
     * Returns null (never throws) on any failure: missing key, unexpected format or corrupted data.
     * Callers rely on this to fall back to plain text for rows stored before encryption existed.
     */
    fun decrypt(encoded: String): String?
}
