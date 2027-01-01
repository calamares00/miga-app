package org.calamares.miga.data.share

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.calamares.miga.data.follow.SocialFeeds
import org.calamares.miga.data.search.SocialPostRecipe
import org.calamares.miga.data.search.YouTubeRecipe

/** A link shared to Miga ("Share" in Instagram or the browser): the recipe to import, and the text it came in. */
data class SharedRecipeLink(val url: String, val text: String)

/**
 * Links shared to Miga as text: a recipe page, an Instagram post or a YouTube video is imported
 * as a recipe (the navigation asks in which book) instead of becoming shopping list items. Kept
 * until consumed, like [ShoppingEvents]. Must be asked before [ShoppingEvents.postText].
 */
object RecipeLinks {

    private val URL = Regex("""https?://[^\s<>"«»]+""")

    /** Words around a link that still make it "just a link" (Instagram adds none, Chrome the page title). */
    private const val MAX_OTHER_CHARS = 200

    private val _event = MutableStateFlow<SharedRecipeLink?>(null)
    val event: StateFlow<SharedRecipeLink?> = _event

    /**
     * The link to import or follow in shared [text]: an Instagram post or profile or a YouTube
     * video or channel anywhere in it, or
     * the only link of a short text (a page shared from the browser, with its title). Null for
     * notes and lists, which stay shopping items.
     */
    fun recipeLinkIn(text: String): String? {
        val links = URL.findAll(text).map { it.value.trimEnd('.', ',', ';', ':', ')', '!', '?') }.toList()
        links.firstOrNull { SocialPostRecipe.isInstagram(it) || YouTubeRecipe.isYouTube(it) || SocialFeeds.parse(it)?.isSource == true }?.let { return it }
        val link = links.singleOrNull() ?: return null
        return link.takeIf { text.replace(URL, "").trim().length <= MAX_OTHER_CHARS }
    }

    /** Returns true when [shared] is a recipe link and it has been stored as an event. */
    fun postText(shared: String?): Boolean {
        val text = shared?.trim().orEmpty()
        val url = recipeLinkIn(text) ?: return false
        _event.value = SharedRecipeLink(url, text)
        return true
    }

    fun consume() {
        _event.value = null
    }
}
