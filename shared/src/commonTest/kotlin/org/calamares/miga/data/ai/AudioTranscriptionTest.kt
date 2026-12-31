package org.calamares.miga.data.ai

import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

/** Which providers take a video's audio, and how it is sent. */
class AudioTranscriptionTest {

    private fun candidate(provider: AiProvider) = AiCandidate(provider, "key", "model")

    @Test
    fun `gemini listens openai groq and mistral transcribe the rest cannot`() {
        assertEquals(AudioSupport.LISTENS, candidate(AiProvider.GEMINI).audioSupport)
        listOf(AiProvider.OPENAI, AiProvider.GROQ, AiProvider.MISTRAL).forEach {
            assertEquals(AudioSupport.TRANSCRIBES, candidate(it).audioSupport, it.name)
            assertTrue(transcriptionService(it)!!.first.endsWith("/audio/transcriptions"), it.name)
        }
        listOf(AiProvider.ANTHROPIC, AiProvider.DEEPSEEK, AiProvider.OPENROUTER, AiProvider.CUSTOM).forEach {
            assertNull(candidate(it).audioSupport, it.name)
            assertNull(transcriptionService(it), it.name)
        }
    }

    @Test
    fun `multipart body with the model and the file`() {
        val body = multipartBody("B", mapOf("model" to "whisper"), "file", "audio.m4a", "audio/mp4", byteArrayOf(65, 66)).decodeToString()
        assertEquals(
            "--B\r\nContent-Disposition: form-data; name=\"model\"\r\n\r\nwhisper\r\n" +
                "--B\r\nContent-Disposition: form-data; name=\"file\"; filename=\"audio.m4a\"\r\nContent-Type: audio/mp4\r\n\r\nAB\r\n--B--\r\n",
            body
        )
    }

    @Test
    fun `gemini request carries the audio before the prompt`() {
        val request = GeminiRequest(
            listOf(GeminiContent(listOf(GeminiPart(inlineData = GeminiInlineData("audio/aac", "AAA")), GeminiPart(text = "hola")))),
            GeminiGenerationConfig()
        )
        val body = aiJson.encodeToString(GeminiRequest.serializer(), request)
        assertTrue(body.contains("\"inline_data\":{\"mime_type\":\"audio/aac\",\"data\":\"AAA\"}"), body)
    }
}
