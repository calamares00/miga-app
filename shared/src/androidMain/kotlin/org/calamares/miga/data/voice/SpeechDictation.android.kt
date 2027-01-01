package org.calamares.miga.data.voice

import org.calamares.miga.data.local.AppContext
import org.calamares.miga.L10n
import org.calamares.miga.R
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale

actual object SpeechDictation {

    actual fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(AppContext.app)

    actual fun startListening(languageTag: String, onResult: (DictationResult) -> Unit): Listening {
        val recognizer = SpeechRecognizer.createSpeechRecognizer(AppContext.app)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            // The language comes from Settings; with the system default an English phone would
            // always dictate in English.
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.forLanguageTag(languageTag).toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle) {
                val text = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                onResult(
                    if (text.isNullOrBlank()) DictationResult.Error(L10n.str(R.string.didnt_catch), isSilence = true)
                    else DictationResult.Success(text)
                )
            }

            override fun onError(error: Int) {
                onResult(DictationResult.Error(describeError(error), isSilence = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT))
            }

            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        recognizer.startListening(intent)
        return object : Listening {
            override fun stop() = recognizer.stopListening()
            override fun close() = recognizer.destroy()
        }
    }

    private fun describeError(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_NO_MATCH -> L10n.str(R.string.didnt_catch_try_again)
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> L10n.str(R.string.no_speech_detected)
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> L10n.str(R.string.no_connection_speech_recognition)
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> L10n.str(R.string.microphone_permission_missing)
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> L10n.str(R.string.speech_recognition_busy_try_again)
        SpeechRecognizer.ERROR_CLIENT -> L10n.str(R.string.couldnt_start_microphone)
        else -> L10n.str(R.string.couldnt_recognise_audio)
    }
}
