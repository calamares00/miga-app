package org.calamares.miga.data.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * A tip of the recipe itself ("Se pueden congelar ya rebozadas"), shown like the bundled cooking
 * tips (see CookingTip): [category] is a TipCategory name, KITCHEN when unknown. A recipe with tips
 * of its own shows them instead of the bundled ones.
 */
@Serializable
data class RecipeTip(val title: String, val body: String = "", val category: String = "KITCHEN") {
    fun cleaned(): RecipeTip? {
        val title = title.trim()
        val body = body.trim()
        if (title.isEmpty() && body.isEmpty()) return null
        // A tip with only a text shows it as its title.
        return if (title.isEmpty()) RecipeTip(body, "", category.trim().uppercase().ifEmpty { "KITCHEN" })
        else RecipeTip(title, body, category.trim().uppercase().ifEmpty { "KITCHEN" })
    }
}

/** A frequently asked question about the recipe and its answer ("¿Se pueden congelar?"). */
@Serializable
data class RecipeFaq(val question: String, val answer: String) {
    fun cleaned(): RecipeFaq? =
        RecipeFaq(question.trim(), answer.trim()).takeIf { it.question.isNotEmpty() && it.answer.isNotEmpty() }
}

/** How the recipe's tips and questions are kept in its row (a JSON list each; null when none). */
object RecipeExtrasJson {
    private val json = Json { ignoreUnknownKeys = true }
    private val tipList = ListSerializer(RecipeTip.serializer())
    private val faqList = ListSerializer(RecipeFaq.serializer())

    fun encodeTips(tips: List<RecipeTip>): String? =
        tips.mapNotNull { it.cleaned() }.takeIf { it.isNotEmpty() }?.let { json.encodeToString(tipList, it) }

    fun decodeTips(text: String?): List<RecipeTip> =
        text?.takeIf { it.isNotBlank() }?.let { runCatching { json.decodeFromString(tipList, it) }.getOrNull() }.orEmpty()

    fun encodeFaq(faq: List<RecipeFaq>): String? =
        faq.mapNotNull { it.cleaned() }.takeIf { it.isNotEmpty() }?.let { json.encodeToString(faqList, it) }

    fun decodeFaq(text: String?): List<RecipeFaq> =
        text?.takeIf { it.isNotBlank() }?.let { runCatching { json.decodeFromString(faqList, it) }.getOrNull() }.orEmpty()
}

fun List<RecipeTip>.cleanedTips(): List<RecipeTip> = mapNotNull { it.cleaned() }
fun List<RecipeFaq>.cleanedFaq(): List<RecipeFaq> = mapNotNull { it.cleaned() }
