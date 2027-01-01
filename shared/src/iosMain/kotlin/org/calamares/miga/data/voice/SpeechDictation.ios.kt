package org.calamares.miga.data.voice

import org.calamares.miga.L10n
import org.calamares.miga.R

/** Not on iPhone yet: the screens hide the microphone, or say it is missing. */
actual object SpeechDictation {
    actual fun isAvailable(): Boolean = false

    actual fun startListening(languageTag: String, onResult: (DictationResult) -> Unit): Listening {
        onResult(DictationResult.Error(L10n.str(R.string.speech_recognition_isnt_available_device)))
        return object : Listening {
            override fun stop() = Unit
            override fun close() = Unit
        }
    }
}
