package org.calamares.miga.data.sync

import org.calamares.miga.data.local.SmallPrefs
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * What this phone remembers about the online books of each connection, besides the database:
 * which server books it already knew (a book online by default is added to the library once, not
 * again after the user removes it) and which downloaded books it offers, once, to keep online.
 */
object OnlineBookPrefs {
    private val prefs = SmallPrefs("online_books")
    private val listed = SmallPrefs("server_books")

    fun known(connectionId: Long): Set<String> =
        prefs.strings("known_$connectionId")

    fun addKnown(connectionId: Long, uids: Collection<String>) {
        val all = known(connectionId) + uids
        prefs.put("known_$connectionId", all)
    }

    /**
     * Books the user has already seen listed in the server's books: one left unticked there is
     * not added behind the user's back.
     */
    fun seenInBookList(connectionId: Long): Set<String> =
        listed.strings("seen_$connectionId")

    fun markSeenInBookList(connectionId: Long, uids: Collection<String>) {
        listed.put("seen_$connectionId", uids.toSet())
    }

    /** Downloaded books to offer to switch to online (see SyncEngine.refreshOnlineBooks). */
    fun offers(connectionId: Long): Set<String> =
        prefs.strings("offer_$connectionId")

    /** Books already offered: never offered again, whatever the answer. */
    fun offered(connectionId: Long): Set<String> =
        prefs.strings("offered_$connectionId")

    fun setOffers(connectionId: Long, uids: Set<String>) {
        prefs.put("offer_$connectionId", uids - offered(connectionId))
    }

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * The server's books as the last sync saw them, so the library can list those this phone does
     * not have ("Available on the server") and say what downloading one takes, without a request.
     */
    fun catalog(connectionId: Long): List<ServerBookDto> =
        prefs.string("catalog_$connectionId")
            ?.let { text -> runCatching { json.decodeFromString(ListSerializer(ServerBookDto.serializer()), text) }.getOrNull() }
            .orEmpty()

    fun storeCatalog(connectionId: Long, books: List<ServerBookDto>) {
        prefs.put("catalog_$connectionId", json.encodeToString(ListSerializer(ServerBookDto.serializer()), books))
    }

    /** The card explaining "Online" and "On the phone" was closed: it is not shown again. */
    fun explained(): Boolean = prefs.boolean("explained")

    fun markExplained() {
        prefs.put("explained", true)
    }

    /** The offer was answered (yes or no). */
    fun markOffered(connectionId: Long, uids: Collection<String>) {
        val done = offered(connectionId) + uids
        prefs.put("offered_$connectionId", done)
        prefs.put("offer_$connectionId", offers(connectionId) - done)
    }
}
