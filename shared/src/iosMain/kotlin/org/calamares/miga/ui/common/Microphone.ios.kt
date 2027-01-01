package org.calamares.miga.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import org.calamares.miga.data.voice.SpeechDictation
import platform.AVFAudio.AVAudioSession
import platform.Speech.SFSpeechRecognizer
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/** Dictation needs two permissions on iPhone: the microphone and speech recognition. */
@Composable
actual fun rememberMicrophone(onAnswer: (Boolean) -> Unit): () -> Unit {
    val answer by rememberUpdatedState(onAnswer)
    return remember { { askForDictation { answer(it) } } }
}

/** Asks for what is not answered yet (the system asks once for each) and tells whether dictation is allowed. */
internal fun askForDictation(onAnswer: (Boolean) -> Unit) {
    AVAudioSession.sharedInstance().requestRecordPermission { _ ->
        SFSpeechRecognizer.requestAuthorization { _ ->
            dispatch_async(dispatch_get_main_queue()) { onAnswer(SpeechDictation.isAllowed()) }
        }
    }
}
