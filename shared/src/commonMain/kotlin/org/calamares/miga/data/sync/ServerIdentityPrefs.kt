package org.calamares.miga.data.sync

import org.calamares.miga.data.local.SmallPrefs


/**
 * Who this phone is on each server (miga-server 1.12.0, GET /sync/me), refreshed on every sync:
 * whether the server knows people at all, the name of the person this phone belongs to, and
 * whether the user was already asked for it ("What's your name?" is asked once per connection,
 * and can be skipped).
 */
object ServerIdentityPrefs {
    private val prefs = SmallPrefs("server_identity")

    /** The server answers /sync/me: it has people (1.12.0 or newer). */
    fun supported(connectionId: Long): Boolean =
        prefs.boolean("supported_$connectionId")

    /** The name of this phone's person on the server; null when it has none or it is not known yet. */
    fun personName(connectionId: Long): String? =
        prefs.string("person_$connectionId")?.takeIf { it.isNotBlank() }

    /** Keeps what the server said about this phone ([me] null: the server has no people). */
    fun store(connectionId: Long, me: SyncMeDto?) {
        prefs.put("supported_$connectionId", me != null)
        prefs.put("person_$connectionId", me?.person?.name?.trim().orEmpty())
    }

    /** The name was already asked for (saved or skipped): not asked again. */
    fun asked(connectionId: Long): Boolean =
        prefs.boolean("asked_$connectionId")

    fun markAsked(connectionId: Long) {
        prefs.put("asked_$connectionId", true)
    }

    /** The connection to ask "What's your name?" for: its server has people and nobody asked yet. */
    fun shouldAsk(connectionId: Long): Boolean =
        supported(connectionId) && !asked(connectionId)

    /** Forgets a removed connection. */
    fun forget(connectionId: Long) {
        prefs.remove("supported_$connectionId")
        prefs.remove("person_$connectionId")
        prefs.remove("asked_$connectionId")
    }
}
