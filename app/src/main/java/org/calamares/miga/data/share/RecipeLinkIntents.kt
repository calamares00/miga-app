package org.calamares.miga.data.share

import android.content.Intent

/** The intents of Android that share a recipe's link, given to the app as [RecipeLinks]. */
object RecipeLinkIntents {

    /** Returns true when [intent] shares a recipe link and it has been stored as an event. */
    fun handle(intent: Intent?): Boolean =
        intent?.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true && RecipeLinks.postText(intent.getStringExtra(Intent.EXTRA_TEXT))
}
