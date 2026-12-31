package org.calamares.miga.data.ai

import kotlin.math.roundToLong
import org.calamares.miga.data.io.send
import org.calamares.miga.data.io.HttpResponse
import org.calamares.miga.data.io.HttpRequest
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.encoding.CompositeDecoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.calamares.miga.data.io.ReadLimits

/** An image already in memory, ready to be sent to a model that can read images. */
class AiImage(val bytes: ByteArray, val mimeType: String)

/** A sound recording for a model that can listen (only Gemini's transport sends it). */
class AiAudio(val bytes: ByteArray, val mimeType: String)

/**
 * A single-turn request to a model.
 *
 * @param expectJson whether the prompt asks for a JSON object; providers with a JSON output mode
 *   (Gemini) use it to get a cleaner answer.
 */
data class AiRequest(
    val prompt: String,
    val maxTokens: Int,
    val images: List<AiImage> = emptyList(),
    val expectJson: Boolean = true,
    val audio: AiAudio? = null,
    /** A public YouTube video for a model that can watch it (only Gemini's transport sends it). */
    val videoUrl: String? = null
)

/** Raw text answer of a model, or a user-facing error built with [org.calamares.miga.data.support.AiErrors]. */
sealed interface AiText {
    data class Success(val text: String) : AiText
    data class Error(val reason: String) : AiText
}

/** Sends an [AiRequest] to one provider's API and returns the model's text. Never throws. */
interface AiTransport {
    suspend fun complete(request: AiRequest, apiKey: String, model: String): AiText
}

private fun transportFor(provider: AiProvider, baseUrl: String?): AiTransport = when (provider) {
    AiProvider.GEMINI -> GeminiTransport
    AiProvider.ANTHROPIC -> AnthropicTransport
    AiProvider.OPENROUTER -> OpenRouterTransport
    AiProvider.OPENAI -> OpenAiTransport
    AiProvider.DEEPSEEK -> DeepSeekTransport
    AiProvider.MISTRAL -> MistralTransport
    AiProvider.GROQ -> GroqTransport
    AiProvider.CUSTOM -> customTransport(baseUrl.orEmpty())
}

/**
 * A provider that is ready to use: it has an API key and a model (a custom server needs its
 * [baseUrl] instead of a key).
 */
data class AiCandidate(val provider: AiProvider, val apiKey: String, val model: String, val baseUrl: String? = null)

/** Runs [request] against this candidate's provider, key and model. */
suspend fun AiCandidate.complete(request: AiRequest): AiText =
    transportFor(provider, baseUrl).complete(request, apiKey, model)

/**
 * Lenient JSON setup shared by every AI client. coerceInputValues turns a null sent for a
 * non-null field with a default value (models sometimes do that) into the default.
 */
val aiJson = Json { ignoreUnknownKeys = true; coerceInputValues = true }

/**
 * Decodes the JSON object contained in a model answer, ignoring any text around it.
 *
 * Values are first adapted to the types [serializer] expects, because models do not always follow
 * the format: decimals in whole-number fields ("prepTimeMinutes": 1.25), numbers sent as text
 * ("quantity": "1/2"), a number where a text is expected or a nullable field left out.
 */
fun <T> decodeAiJson(serializer: KSerializer<T>, text: String): T {
    val tree = aiJson.parseToJsonElement(extractJsonObject(text))
    return aiJson.decodeFromJsonElement(serializer, coerceToDescriptor(tree, serializer.descriptor))
}

/** Rewrites [element] so its primitive values match the kinds described by [descriptor]. */
@OptIn(ExperimentalSerializationApi::class)
fun coerceToDescriptor(element: JsonElement, descriptor: SerialDescriptor): JsonElement =
    when (descriptor.kind) {
        StructureKind.CLASS, StructureKind.OBJECT -> (element as? JsonObject)?.let { obj ->
            val fields = obj.mapValues { (key, value) ->
                val index = descriptor.getElementIndex(key)
                if (index == CompositeDecoder.UNKNOWN_NAME) value else coerceToDescriptor(value, descriptor.getElementDescriptor(index))
            }.toMutableMap()
            // A nullable field without a default that the model left out is read as null.
            for (index in 0 until descriptor.elementsCount) {
                val name = descriptor.getElementName(index)
                if (name !in fields && descriptor.getElementDescriptor(index).isNullable && !descriptor.isElementOptional(index)) {
                    fields[name] = JsonNull
                }
            }
            JsonObject(fields)
        } ?: element
        StructureKind.LIST -> (element as? JsonArray)?.let { array ->
            JsonArray(array.map { coerceToDescriptor(it, descriptor.getElementDescriptor(0)) })
        } ?: element
        PrimitiveKind.INT, PrimitiveKind.LONG, PrimitiveKind.SHORT, PrimitiveKind.BYTE ->
            coerceNumber(element, descriptor) { value -> JsonPrimitive(value.roundToLong()) }
        PrimitiveKind.DOUBLE, PrimitiveKind.FLOAT ->
            coerceNumber(element, descriptor) { value -> JsonPrimitive(value) }
        PrimitiveKind.STRING -> (element as? JsonPrimitive)?.takeIf { !it.isString && element !is JsonNull }
            ?.let { JsonPrimitive(it.content) } ?: element
        else -> element
    }

/**
 * Turns a numeric value sent as a decimal or as text into [build]'s number. Text that is not a
 * number becomes null when the field allows it and is left untouched otherwise.
 */
@OptIn(ExperimentalSerializationApi::class)
private fun coerceNumber(element: JsonElement, descriptor: SerialDescriptor, build: (Double) -> JsonPrimitive): JsonElement {
    val primitive = element as? JsonPrimitive ?: return element
    if (primitive is JsonNull) return element
    val value = parseLooseNumber(primitive.content)
    return when {
        value != null && value.isFinite() -> build(value)
        descriptor.isNullable -> JsonNull
        else -> element
    }
}

/** Parses "12", "1.5", "1,5", "1/2" or "1 1/2"; null for anything else. */
fun parseLooseNumber(text: String): Double? {
    val trimmed = text.trim().replace(',', '.')
    trimmed.toDoubleOrNull()?.let { return it }
    val mixed = Regex("""^(\d+)\s+(\d+)/(\d+)$""").matchEntire(trimmed)
    if (mixed != null) {
        val (whole, numerator, denominator) = mixed.destructured
        if (denominator.toDouble() != 0.0) return whole.toDouble() + numerator.toDouble() / denominator.toDouble()
    }
    val fraction = Regex("""^(\d+(?:\.\d+)?)/(\d+(?:\.\d+)?)$""").matchEntire(trimmed)
    if (fraction != null) {
        val (numerator, denominator) = fraction.destructured
        if (denominator.toDouble() != 0.0) return numerator.toDouble() / denominator.toDouble()
    }
    return null
}

/**
 * Returns the outermost `{...}` block of [raw]. Models sometimes wrap the JSON in Markdown fences
 * or add a sentence before or after it even when asked for JSON only.
 */
fun extractJsonObject(raw: String): String {
    val trimmed = raw.trim()
    val start = trimmed.indexOf('{')
    val end = trimmed.lastIndexOf('}')
    return if (start >= 0 && end > start) trimmed.substring(start, end + 1) else trimmed
}

/** JSON POST; the "AI is working" notification ends at once when the task is cancelled (see [send]). */
suspend fun postJson(url: String, body: String, headers: Map<String, String>, timeoutMillis: Int): HttpResponse = send(
    HttpRequest(
        url, "POST", mapOf("Content-Type" to "application/json") + headers, body.encodeToByteArray(),
        connectTimeoutMillis = timeoutMillis, maxBytes = ReadLimits.API_JSON_BYTES
    )
)

suspend fun getJson(url: String, headers: Map<String, String>, timeoutMillis: Int): HttpResponse =
    send(HttpRequest(url, headers = headers, connectTimeoutMillis = timeoutMillis, maxBytes = ReadLimits.API_JSON_BYTES))
