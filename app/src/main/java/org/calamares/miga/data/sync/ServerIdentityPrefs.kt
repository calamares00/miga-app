package org.calamares.miga.data.sync

import android.content.Context
import androidx.core.content.edit

/**
 * Who this phone is on each server (miga-server 1.12.0, GET /sync/me), refreshed on every sync:
 * whether the server knows people at all, the name of the person this phone belongs to, and
 * whether the user was already asked for it ("What's your name?" is asked once per connection,
 * and can be skipped).
 */
object ServerIdentityPrefs {
    private const val PREFS = "server_identity"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** The server answers /sync/me: it has people (1.12.0 or newer). */
    fun supported(context: Context, connectionId: Long): Boolean =
        prefs(context).getBoolean("supported_$connectionId", false)

    /** The name of this phone's person on the server; null when it has none or it is not known yet. */
    fun personName(context: Context, connectionId: Long): String? =
        prefs(context).getString("person_$connectionId", null)?.takeIf { it.isNotBlank() }

    /** Keeps what the server said about this phone ([me] null: the server has no people). */
    fun store(context: Context, connectionId: Long, me: SyncMeDto?) {
        prefs(context).edit {
            putBoolean("supported_$connectionId", me != null)
            putString("person_$connectionId", me?.person?.name?.trim().orEmpty())
        }
    }

    /** The name was already asked for (saved or skipped): not asked again. */
    fun asked(context: Context, connectionId: Long): Boolean =
        prefs(context).getBoolean("asked_$connectionId", false)

    fun markAsked(context: Context, connectionId: Long) {
        prefs(context).edit { putBoolean("asked_$connectionId", true) }
    }

    /** The connection to ask "What's your name?" for: its server has people and nobody asked yet. */
    fun shouldAsk(context: Context, connectionId: Long): Boolean =
        supported(context, connectionId) && !asked(context, connectionId)

    /** Forgets a removed connection. */
    fun forget(context: Context, connectionId: Long) {
        prefs(context).edit {
            remove("supported_$connectionId")
            remove("person_$connectionId")
            remove("asked_$connectionId")
        }
    }
}
