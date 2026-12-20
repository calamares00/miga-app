package org.calamares.miga.data.sync

import android.content.Context
import androidx.core.content.edit
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * What this phone remembers about the online books of each connection, besides the database:
 * which server books it already knew (a book online by default is added to the library once, not
 * again after the user removes it) and which downloaded books it offers, once, to keep online.
 */
object OnlineBookPrefs {
    private const val PREFS = "online_books"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun known(context: Context, connectionId: Long): Set<String> =
        prefs(context).getStringSet("known_$connectionId", emptySet()).orEmpty()

    fun addKnown(context: Context, connectionId: Long, uids: Collection<String>) {
        val all = known(context, connectionId) + uids
        prefs(context).edit { putStringSet("known_$connectionId", all) }
    }

    /**
     * Books the user has already seen listed in the server's books (ServerBooksViewModel keeps
     * them): one left unticked there is not added behind the user's back.
     */
    fun seenInBookList(context: Context, connectionId: Long): Set<String> =
        context.applicationContext.getSharedPreferences("server_books", Context.MODE_PRIVATE)
            .getStringSet("seen_$connectionId", emptySet()).orEmpty()

    /** Downloaded books to offer to switch to online (see SyncEngine.refreshOnlineBooks). */
    fun offers(context: Context, connectionId: Long): Set<String> =
        prefs(context).getStringSet("offer_$connectionId", emptySet()).orEmpty()

    /** Books already offered: never offered again, whatever the answer. */
    fun offered(context: Context, connectionId: Long): Set<String> =
        prefs(context).getStringSet("offered_$connectionId", emptySet()).orEmpty()

    fun setOffers(context: Context, connectionId: Long, uids: Set<String>) {
        prefs(context).edit { putStringSet("offer_$connectionId", uids - offered(context, connectionId)) }
    }

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * The server's books as the last sync saw them, so the library can list those this phone does
     * not have ("Available on the server") and say what downloading one takes, without a request.
     */
    fun catalog(context: Context, connectionId: Long): List<ServerBookDto> =
        prefs(context).getString("catalog_$connectionId", null)
            ?.let { text -> runCatching { json.decodeFromString(ListSerializer(ServerBookDto.serializer()), text) }.getOrNull() }
            .orEmpty()

    fun storeCatalog(context: Context, connectionId: Long, books: List<ServerBookDto>) {
        prefs(context).edit { putString("catalog_$connectionId", json.encodeToString(ListSerializer(ServerBookDto.serializer()), books)) }
    }

    /** The card explaining "Online" and "On the phone" was closed: it is not shown again. */
    fun explained(context: Context): Boolean = prefs(context).getBoolean("explained", false)

    fun markExplained(context: Context) {
        prefs(context).edit { putBoolean("explained", true) }
    }

    /** The offer was answered (yes or no). */
    fun markOffered(context: Context, connectionId: Long, uids: Collection<String>) {
        val done = offered(context, connectionId) + uids
        prefs(context).edit {
            putStringSet("offered_$connectionId", done)
            putStringSet("offer_$connectionId", offers(context, connectionId) - done)
        }
    }
}
