package org.calamares.miga.data.share

import android.content.Intent

/** The intents of Android that ask for the shopping list, given to its screen as [ShoppingEvents]. */
object ShoppingIntents {

    const val ACTION_QUICK_ADD = "org.calamares.miga.action.SHOPPING_QUICK_ADD"
    const val ACTION_OPEN = "org.calamares.miga.action.SHOPPING_OPEN"
    /** List to open or add to, from a list widget. */
    const val EXTRA_LIST_UID = "org.calamares.miga.extra.LIST_UID"

    /**
     * Returns true when [intent] was meant for the shopping list and has been stored as an event.
     */
    fun handle(intent: Intent?): Boolean {
        intent ?: return false
        when {
            intent.action == ACTION_QUICK_ADD -> ShoppingEvents.post(ShoppingEvent.QuickAdd)
            intent.action == ACTION_OPEN -> ShoppingEvents.post(ShoppingEvent.Open(intent.getStringExtra(EXTRA_LIST_UID)))
            intent.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true ->
                return ShoppingEvents.postText(intent.getStringExtra(Intent.EXTRA_TEXT))
            else -> return false
        }
        return true
    }
}
