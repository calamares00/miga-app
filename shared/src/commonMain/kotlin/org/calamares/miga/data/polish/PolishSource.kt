package org.calamares.miga.data.polish

import org.calamares.miga.data.model.formatIngredientText
import org.calamares.miga.data.search.PageFetchResult
import org.calamares.miga.data.search.RecipeUrlFetcher
import org.calamares.miga.data.search.SchemaOrgRecipe
import org.calamares.miga.data.search.SocialPostRecipe
import org.calamares.miga.data.search.UrlFetchResult
import org.calamares.miga.data.search.YouTubeRecipe
import org.calamares.miga.data.vision.RecipeVisionResultDto
import kotlinx.coroutines.CancellationException

/**
 * What a recipe's source says, read again for "Improve recipe" so it can complete what the recipe
 * lacks (tips, frequent questions, times, text lost from a step): a web page's description, times,
 * ingredients, steps, tips and questions, a video's description or a post's caption. Null when the source is not a link or cannot be read.
 */
object PolishSource {

    private val LINK = Regex("""https?://[^\s<>"')\]]+""")
    private const val MAX_CHARS = 12_000

    suspend fun read(source: String): String? = try {
        readLink(source)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private suspend fun readLink(source: String): String? {
        val url = LINK.find(source)?.value?.trimEnd('.', ',', ';') ?: return null
        YouTubeRecipe.videoId(url)?.let { id ->
            val page = RecipeUrlFetcher.fetchPage(YouTubeRecipe.watchUrl(id)) as? PageFetchResult.Success ?: return null
            val video = YouTubeRecipe.read(page.html, id) ?: return null
            return listOfNotNull(video.title, video.description).joinToString("\n\n").take(MAX_CHARS)
        }
        val page = RecipeUrlFetcher.fetchPage(url) as? PageFetchResult.Success ?: return null
        if (SocialPostRecipe.isSocialNetwork(url)) {
            var post = SocialPostRecipe.read(page.html, page.url)
            SocialPostRecipe.instagramEmbedUrl(page.url)?.let { embedUrl ->
                (RecipeUrlFetcher.fetchPage(embedUrl) as? PageFetchResult.Success)?.let { embed ->
                    post = SocialPostRecipe.withEmbed(post, SocialPostRecipe.readInstagramEmbed(embed.html), page.url)
                }
            }
            return post?.text?.take(MAX_CHARS)
        }
        val recipe = SchemaOrgRecipe.parse(page.html, page.url)?.recipe
        if (recipe == null) {
            // Without the standard format, the page's readable text.
            return (RecipeUrlFetcher.readableText(page.html) as? UrlFetchResult.Success)?.text?.take(MAX_CHARS)
        }
        return recipeText(recipe).ifEmpty { null }
    }

    /** What a page's standard recipe data says, for the polish prompt. */
    internal fun recipeText(recipe: RecipeVisionResultDto): String = buildString {
        if (recipe.notes.isNotBlank()) append(recipe.notes).append("\n\n")
        recipe.prepTimeMinutes?.let { append("Preparation: $it min\n") }
        recipe.cookTimeMinutes?.let { append("Cooking: $it min\n") }
        // Only to put back what the recipe lost: the prompt forbids changing it otherwise.
        val ingredients = recipe.ingredientGroups.flatMap { it.ingredients }.filter { it.name.isNotBlank() }
        if (ingredients.isNotEmpty()) {
            append("\nIngredients:\n")
            ingredients.forEach { append("- ").append(formatIngredientText(it.name, it.quantity, it.unit)).append('\n') }
        }
        val steps = recipe.stepGroups.flatMap { it.instructions }.filter { it.isNotBlank() }
        if (steps.isNotEmpty()) {
            append("\nSteps:\n")
            steps.forEach { append("- ").append(it).append('\n') }
        }
        if (recipe.recipeTips.isNotEmpty()) {
            append("\nTips:\n")
            recipe.recipeTips.forEach { append("- ").append(listOf(it.title, it.body).filter(String::isNotBlank).joinToString(": ")).append('\n') }
        }
        if (recipe.faq.isNotEmpty()) {
            append("\nFrequently asked questions:\n")
            recipe.faq.forEach { append("- ").append(it.question).append(' ').append(it.answer).append('\n') }
        }
    }.trim().take(MAX_CHARS)
}
