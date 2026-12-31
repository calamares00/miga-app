package org.calamares.miga.data.share

import android.content.Intent

/**
 * App shortcuts (long press on the app icon, see res/xml/shortcuts.xml) that open a screen, given
 * to the navigation as [NewRecipeRequest]. "Add to shopping list" reuses [ShoppingIntents.ACTION_QUICK_ADD].
 */
object AppShortcuts {

    const val ACTION_NEW_RECIPE = "org.calamares.miga.action.NEW_RECIPE"

    fun handle(intent: Intent?): Boolean {
        if (intent?.action != ACTION_NEW_RECIPE) return false
        NewRecipeRequest.post()
        return true
    }
}
