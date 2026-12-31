package org.calamares.miga.data.repository

import org.calamares.miga.data.local.TokenCipher
import org.calamares.miga.data.local.entity.SyncConnectionEntity
import org.calamares.miga.data.model.SyncConnection

/**
 * The "?: accessToken" fallback is deliberate: decrypt returns null (it does not throw) for rows
 * stored before the token was encrypted, and in that case the plain value is still valid.
 */
fun SyncConnectionEntity.toDomain(): SyncConnection {
    val decryptedToken = TokenCipher.decrypt(accessToken) ?: accessToken
    return SyncConnection(id, label, serverUrl, namespaceId, decryptedToken, lastSyncedRevision, lastSyncedAt, lastSyncError, syncShopping, shoppingPulled)
}
