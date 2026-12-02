package org.calamares.miga.data.search

import android.content.Context
import kotlinx.coroutines.withContext
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.data.ai.AiProgressReporter
import org.calamares.miga.data.ai.KnownLabels
import org.calamares.miga.data.ai.aiCandidates
import org.calamares.miga.data.ai.audioSupport
import org.calamares.miga.data.ai.runAi
import org.calamares.miga.data.follow.WebFeeds
import org.calamares.miga.data.local.SettingsRepository
import org.calamares.miga.data.model.SourceText
import org.calamares.miga.data.support.AppDispatchers
import org.calamares.miga.data.vision.FoundTipDto
import org.calamares.miga.data.vision.RecipeVisionResult
import org.calamares.miga.data.vision.RecipeVisionResultDto

/** What importing a link found. */
sealed interface UrlImportOutcome {
    /**
     * A recipe. [byAi]: written by the cooking assistant; otherwise read as it is (schema.org or a
     * post's caption), which the editor then improves with the assistant when there is one.
     * [photoUrl] is downloaded by the editor; [extraTips] are offered after it.
     */
    data class Found(
        val recipe: RecipeVisionResultDto,
        val byAi: Boolean,
        val photoUrl: String?,
        val extraTips: List<FoundTipDto> = emptyList(),
        val tipsSource: String = ""
    ) : UrlImportOutcome

    /** A cooking tip instead of a recipe. */
    data class Tip(val tip: FoundTipDto, val source: String) : UrlImportOutcome

    /** Nothing to import, and why. */
    data class Error(val reason: String) : UrlImportOutcome
}

/**
 * Finds the recipe behind a link, from the cheapest way to the most expensive: the page's
 * standard recipe (schema.org), a post's caption, a YouTube video's description or its cook's
 * website, and only then the cooking assistant (reading the page, listening to a reel, watching a
 * video). It fills nothing: the editor applies the outcome, so Favourites can run it first and
 * open the editor only when there is something to show.
 */
class UrlRecipeImport(
    private val context: Context,
    private val settings: SettingsRepository,
    private val known: KnownLabels,
    private val progress: AiProgressReporter
) {

    suspend fun run(url: String): UrlImportOutcome {
        YouTubeRecipe.videoId(url)?.let { return youTube(it) }
        progress.step(L10n.str(if (SocialPostRecipe.isInstagram(url)) R.string.ai_step_downloading_post else R.string.ai_step_downloading_page))
        val page = when (val fetched = RecipeUrlFetcher.fetchPage(url)) {
            is PageFetchResult.Success -> fetched
            is PageFetchResult.Error -> return UrlImportOutcome.Error(fetched.reason)
        }
        val structured = withContext(AppDispatchers.default) { SchemaOrgRecipe.parse(page.html, page.url) }
        // Some sites give the standard recipe without its steps (Hogarmanía: only the
        // ingredients, all in one list): with the assistant the whole page is read instead.
        val incomplete = structured != null && !structured.hasSteps() && settings.aiCandidates().isNotEmpty()
        if (structured != null && !incomplete) {
            progress.step(L10n.str(R.string.ai_step_found_in_page))
            return read(structured)
        }
        if (incomplete) progress.step(L10n.str(R.string.ai_step_page_recipe_incomplete))
        // Instagram and similar posts: the recipe is in the caption.
        val pagePost = withContext(AppDispatchers.default) { SocialPostRecipe.read(page.html, page.url) }
        // Instagram's embed page has the photo without the play button (and the caption, when
        // the post's page hides it).
        val postUrl = listOf(page.url, url).firstOrNull { SocialPostRecipe.isInstagram(it) } ?: page.url
        val embed = SocialPostRecipe.instagramEmbedUrl(postUrl)?.let { embedUrl ->
            (RecipeUrlFetcher.fetchPage(embedUrl) as? PageFetchResult.Success)?.let { embedPage ->
                withContext(AppDispatchers.default) { SocialPostRecipe.readInstagramEmbed(embedPage.html) }
            }
        }
        val post = SocialPostRecipe.withEmbed(pagePost, embed, postUrl)
        val fromPost = post?.let { withContext(AppDispatchers.default) { SocialPostRecipe.parse(it) } }
        if (fromPost != null) {
            progress.step(L10n.str(R.string.ai_step_found_in_post))
            return read(fromPost.withSource(postSource(post)))
        }
        if (post != null) progress.step(L10n.str(R.string.ai_step_post_without_recipe))
        val elsewhere = post?.let { SocialPostRecipe.recipeElsewhere(it) }
        // A video without the recipe in its caption: it is usually told aloud.
        val videoUrl = embed?.videoUrl
        if (post != null && videoUrl != null && settings.aiCandidates().any { it.audioSupport != null }) {
            progress.step(L10n.str(R.string.ai_step_downloading_video))
            val audio = PostAudioExtractor.fromVideo(context, videoUrl)
            if (audio != null) {
                val result = progress.doing(::listeningAudio) {
                    settings.runAi<RecipeVisionResult>(
                        accepts = { it.audioSupport != null },
                        errorOf = { (it as? RecipeVisionResult.Error)?.reason },
                        error = { RecipeVisionResult.Error(it) },
                        progress = progress
                    ) { ai -> ai.importRecipeFromPostAudio(post, audio, known, progress) }
                }
                return when (result) {
                    is RecipeVisionResult.Success -> {
                        val recipe = result.recipe.copy(
                            source = postSource(post),
                            notes = listOf(result.recipe.notes, L10n.str(R.string.recipe_from_video_note)).filter { it.isNotBlank() }.joinToString("\n\n")
                        )
                        UrlImportOutcome.Found(recipe, byAi = true, photoUrl = post.imageUrl, extraTips = result.recipe.tips, tipsSource = postSource(post))
                    }
                    is RecipeVisionResult.Error -> UrlImportOutcome.Error(
                        elsewhere?.let { L10n.str(R.string.web_import_post_recipe_elsewhere, it) } ?: result.reason
                    )
                    is RecipeVisionResult.Tip -> UrlImportOutcome.Tip(result.tip, postSource(post))
                    null -> UrlImportOutcome.Error(L10n.str(R.string.ai_no_provider))
                }
            }
        }
        elsewhere?.let { return UrlImportOutcome.Error(L10n.str(R.string.web_import_post_recipe_elsewhere, it)) }
        if (post == null && SocialPostRecipe.isInstagram(url)) return UrlImportOutcome.Error(L10n.str(R.string.web_import_instagram_no_text))
        if (settings.aiCandidates().isEmpty()) {
            return UrlImportOutcome.Error(L10n.str(if (post != null) R.string.web_import_post_needs_assistant else R.string.web_import_needs_assistant))
        }
        if (post == null && structured == null) progress.step(L10n.str(R.string.ai_step_page_not_standard))
        val pageText = if (post != null) postText(post) else when (val text = RecipeUrlFetcher.readableText(page.html)) {
            is UrlFetchResult.Success -> text.text
            is UrlFetchResult.Error -> return UrlImportOutcome.Error(text.reason)
        }
        val result = progress.doing(::readingPage) {
            settings.runAi<RecipeVisionResult>(
                errorOf = { (it as? RecipeVisionResult.Error)?.reason },
                error = { RecipeVisionResult.Error(it) },
                progress = progress
            ) { ai -> ai.importRecipeFromPage(post?.url ?: url, pageText, known, standard = structured?.recipe) }
        } ?: RecipeVisionResult.Error(L10n.str(R.string.ai_no_provider))
        return when (result) {
            is RecipeVisionResult.Success -> {
                val recipe = if (post != null) result.recipe.copy(source = postSource(post)) else result.recipe
                UrlImportOutcome.Found(
                    recipe,
                    byAi = true,
                    photoUrl = post?.imageUrl ?: structured?.imageUrl ?: SchemaOrgRecipe.pageImage(page.html),
                    extraTips = result.recipe.tips,
                    tipsSource = recipe.source.ifBlank { url }
                )
            }
            // The incomplete standard recipe is better than nothing.
            is RecipeVisionResult.Error -> if (structured != null) read(structured) else UrlImportOutcome.Error(result.reason)
            is RecipeVisionResult.Tip -> UrlImportOutcome.Tip(result.tip, if (post != null) postSource(post) else url)
        }
    }

    /**
     * A YouTube video, from the cheapest source to the most expensive: its description written as
     * a recipe, the recipe on the cook's website linked from it (schema.org), Gemini watching the
     * video, or another assistant reading the description.
     */
    private suspend fun youTube(id: String): UrlImportOutcome {
        progress.step(L10n.str(R.string.ai_step_downloading_video_page))
        val page = RecipeUrlFetcher.fetchPage(YouTubeRecipe.watchUrl(id), RecipeUrlFetcher.PLAIN_USER_AGENT) as? PageFetchResult.Success
        val video = page?.let { withContext(AppDispatchers.default) { YouTubeRecipe.read(it.html, id) } }
            ?: (RecipeUrlFetcher.fetchPage(YouTubeRecipe.oEmbedUrl(id)) as? PageFetchResult.Success)?.let { YouTubeRecipe.readOEmbed(it.html, id) }
            ?: return UrlImportOutcome.Error(L10n.str(R.string.youtube_unavailable))
        val post = YouTubeRecipe.asPost(video)
        withContext(AppDispatchers.default) { SocialPostRecipe.parse(post) }?.let {
            progress.step(L10n.str(R.string.ai_step_found_in_description))
            return read(it.withSource(postSource(post)))
        }
        progress.step(L10n.str(R.string.ai_step_description_without_recipe))
        // From the cook's website: the source names the video and the page.
        val withPage = { page: String -> postSource(post, listOf(L10n.str(R.string.source_kind_website) to page)) }
        val linkedPages = mutableListOf<PageFetchResult.Success>()
        for (link in YouTubeRecipe.recipePageLinks(video.description)) {
            progress.step(L10n.str(R.string.ai_step_reading_author_site_x, WebFeeds.hostOf(link)))
            val linked = RecipeUrlFetcher.fetchPage(link) as? PageFetchResult.Success ?: continue
            val read = withContext(AppDispatchers.default) { SchemaOrgRecipe.parse(linked.html, linked.url) }?.takeIf { it.hasSteps() }
            if (read == null) {
                progress.step(L10n.str(R.string.ai_step_page_not_standard))
                linkedPages += linked
                continue
            }
            return read(SchemaRecipe(read.recipe.copy(source = withPage(linked.url)), read.imageUrl ?: video.thumbnailUrl))
        }
        val candidates = settings.aiCandidates()
        if (candidates.isEmpty()) return UrlImportOutcome.Error(L10n.str(R.string.youtube_needs_assistant))
        // The cook's website without the standard format: the assistant reads it, which costs less
        // than watching the video and has the exact quantities.
        for (linked in linkedPages) {
            val text = (RecipeUrlFetcher.readableText(linked.html) as? UrlFetchResult.Success)?.text ?: continue
            val result = progress.doing(::readingPage) {
                settings.runAi<RecipeVisionResult>(
                    errorOf = { (it as? RecipeVisionResult.Error)?.reason },
                    error = { RecipeVisionResult.Error(it) },
                    progress = progress
                ) { ai -> ai.importRecipeFromPage(linked.url, text, known) }
            }
            if (result is RecipeVisionResult.Success) {
                return UrlImportOutcome.Found(
                    result.recipe.copy(source = withPage(linked.url)), byAi = true, photoUrl = video.thumbnailUrl,
                    extraTips = result.recipe.tips, tipsSource = withPage(linked.url)
                )
            }
        }
        val watches = candidates.any { it.watchesYouTube }
        if (!watches && video.description.isNullOrBlank()) return UrlImportOutcome.Error(L10n.str(R.string.youtube_needs_gemini))
        val result = progress.doing(if (watches) ::watchingVideo else ::readingDescription) {
            if (watches) {
                settings.runAi<RecipeVisionResult>(
                    accepts = { it.watchesYouTube },
                    errorOf = { (it as? RecipeVisionResult.Error)?.reason },
                    error = { RecipeVisionResult.Error(it) },
                    progress = progress
                ) { ai -> ai.importRecipeFromYouTube(video, known) }
            } else {
                settings.runAi<RecipeVisionResult>(
                    errorOf = { (it as? RecipeVisionResult.Error)?.reason },
                    error = { RecipeVisionResult.Error(it) },
                    progress = progress
                ) { ai -> ai.importRecipeFromPage(video.url, postText(post), known) }
            }
        } ?: RecipeVisionResult.Error(L10n.str(R.string.ai_no_provider))
        return when (result) {
            is RecipeVisionResult.Success -> {
                val notes = if (watches) listOf(result.recipe.notes, L10n.str(R.string.recipe_from_video_note)) else listOf(result.recipe.notes)
                UrlImportOutcome.Found(
                    result.recipe.copy(source = postSource(post), notes = notes.filter { it.isNotBlank() }.joinToString("\n\n")),
                    byAi = true, photoUrl = video.thumbnailUrl, extraTips = result.recipe.tips, tipsSource = postSource(post)
                )
            }
            // Without Gemini, a description with no recipe gets the explanation of what is missing.
            is RecipeVisionResult.Error -> UrlImportOutcome.Error(
                if (!watches && result.reason == L10n.str(R.string.no_recipe_was_found_page)) L10n.str(R.string.youtube_needs_gemini) else result.reason
            )
            is RecipeVisionResult.Tip -> UrlImportOutcome.Tip(result.tip, postSource(post))
        }
    }

    /** A recipe read as it is, without the assistant (the editor improves it afterwards). */
    private fun read(recipe: SchemaRecipe) = UrlImportOutcome.Found(recipe.recipe, byAi = false, photoUrl = recipe.imageUrl)

    // What the assistant does while it works, as a step with its provider ("Gemini is reading the page").
    private fun listeningAudio(provider: String) = L10n.str(R.string.ai_doing_listening_audio, provider)
    private fun readingPage(provider: String) = L10n.str(R.string.ai_doing_reading_page, provider)
    private fun watchingVideo(provider: String) = L10n.str(R.string.ai_doing_watching_video, provider)
    private fun readingDescription(provider: String) = L10n.str(R.string.ai_doing_reading_description, provider)

    /**
     * The source of a recipe from a post: "[@user](profile) - [reel](post)" (see SourceText), with
     * [more] links after it (the cook's website).
     */
    private fun postSource(post: SocialPost, more: List<Pair<String, String>> = emptyList()): String {
        val kind = when {
            post.site == "YouTube" -> R.string.source_kind_video
            SocialPostRecipe.isReel(post.url) -> R.string.source_kind_reel
            else -> R.string.source_kind_post
        }
        return SourceText.post(post.author, post.authorUrl, listOf(L10n.str(kind) to post.url) + more)
    }

    private fun SchemaRecipe.withSource(source: String) = copy(recipe = recipe.copy(source = source))

    /** What the assistant reads of a post: its caption, saying where it was posted and by whom. */
    private fun postText(post: SocialPost): String =
        listOfNotNull("${post.site}${post.author?.let { " ($it)" }.orEmpty()}", post.text).joinToString("\n\n")
}
