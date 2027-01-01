package org.calamares.miga.data.voice

sealed interface DictationResult {
    data class Success(val text: String) : DictationResult

    /** [isSilence]: nothing (or nothing understandable) was said, not worth reporting when listening continuously. */
    data class Error(val reason: String, val isSilence: Boolean = false) : DictationResult
}

/** A dictation under way. */
interface Listening {
    /** No more speech: what was said until now becomes the result. */
    fun stop()

    /** Ends it, with no result. Also needed once finished, to free the microphone. */
    fun close()
}

/**
 * The phone's own speech recognition. Transcription does not depend on the AI provider; the raw
 * text can be tidied up afterwards with the AI (see cleanUpDictation).
 */
expect object SpeechDictation {
    fun isAvailable(): Boolean

    /**
     * Starts listening in [languageTag] (e.g. "es-ES") and calls [onResult] exactly once when done,
     * with a result or an error. The caller closes the returned [Listening] (see the
     * DisposableEffect in the screen that uses it).
     */
    fun startListening(languageTag: String, onResult: (DictationResult) -> Unit): Listening
}
