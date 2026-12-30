package org.calamares.miga.data.nutrition

import kotlinx.serialization.Serializable
import org.calamares.miga.data.ai.AiCandidate
import org.calamares.miga.data.ai.AiRequest
import org.calamares.miga.data.ai.AiText
import org.calamares.miga.data.ai.complete
import org.calamares.miga.data.ai.decodeAiJson
import org.calamares.miga.data.ai.outputLanguageInstruction
import org.calamares.miga.data.support.AiErrors
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive

private const val NUTRITION_MAX_TOKENS = 1024

sealed interface RecipeNutritionResult {
    data class Success(val caloriesPerServing: Int, val proteinGrams: Double, val carbsGrams: Double, val fatGrams: Double) :
        RecipeNutritionResult
    data class Error(val reason: String) : RecipeNutritionResult
}

@Serializable
internal data class RecipeNutritionResultDto(
    val caloriesPerServing: Int = 0,
    val proteinGrams: Double = 0.0,
    val carbsGrams: Double = 0.0,
    val fatGrams: Double = 0.0
)

/** Estimates the approximate nutrition per serving from the ingredients, method and servings. */
suspend fun AiCandidate.analyzeNutrition(ingredientsText: String, stepsText: String, servings: Int): RecipeNutritionResult =
    when (val result = complete(AiRequest(buildNutritionPrompt(ingredientsText, stepsText, servings), NUTRITION_MAX_TOKENS))) {
        is AiText.Error -> RecipeNutritionResult.Error(result.reason)
        is AiText.Success -> try {
            val dto = decodeAiJson(RecipeNutritionResultDto.serializer(), result.text)
            RecipeNutritionResult.Success(dto.caloriesPerServing, dto.proteinGrams, dto.carbsGrams, dto.fatGrams)
        } catch (e: Exception) {
            coroutineContext.ensureActive()
            RecipeNutritionResult.Error(AiErrors.badResponse(e, result.text))
        }
    }

internal fun buildNutritionPrompt(ingredientsText: String, stepsText: String, servings: Int): String = """
You are an assistant that estimates the approximate nutritional information of a recipe from its
ingredients, how it is cooked and the number of servings.

Ingredients (for $servings serving(s) in total):
$ingredientsText

Method:
$stepsText

Return ONLY a compact JSON object (no indentation or line breaks) with exactly this format, with no explanations or extra text, with the
estimate PER SERVING (the recipe total divided by $servings, not the total):
{ "caloriesPerServing": integer, "proteinGrams": number, "carbsGrams": number, "fatGrams": number }
Work out the total of the recipe first, ingredient by ingredient, and then divide it. Count only
what is eaten: of the oil for deep frying, the part the food absorbs (about a tenth of it); of a brine,
a marinade or a salt crust that is thrown away, almost nothing; of meat, fish and shellfish weighed
with bones or shells, the edible part. If the result is above 1200 kcal per serving, check that no
amount or unit was misread before answering; keep it when the amounts really give that.
This is a rough estimate based on typical ingredients, not an exact lab analysis; if an ingredient
is ambiguous, use a reasonable estimate instead of leaving it blank or at zero.
""".trimIndent() + outputLanguageInstruction()
