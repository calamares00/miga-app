package org.calamares.miga.data.voice

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.calamares.miga.L10n
import org.calamares.miga.R
import platform.AVFAudio.AVAudioEngine
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryRecord
import platform.AVFAudio.AVAudioSessionModeMeasurement
import platform.AVFAudio.AVAudioSessionRecordPermissionGranted
import platform.AVFAudio.AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation
import platform.AVFAudio.setActive
import platform.Foundation.NSLocale
import platform.Speech.SFSpeechAudioBufferRecognitionRequest
import platform.Speech.SFSpeechRecognitionTask
import platform.Speech.SFSpeechRecognizer
import platform.Speech.SFSpeechRecognizerAuthorizationStatus
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * The iPhone's own speech recognition, on the phone itself where the language allows it (otherwise
 * Apple's servers do it). It does not stop by itself when the talking ends, as Android's does, so
 * a pause of [PAUSE] ends the dictation here.
 */
@OptIn(ExperimentalForeignApi::class)
actual object SpeechDictation {
    private val PAUSE = 2.seconds
    private val NOTHING_SAID = 8.seconds

    /** How long the recognizer gets to give its last word once the microphone is closed. */
    private val LAST_WORD = 3.seconds

    actual fun isAvailable(): Boolean = SFSpeechRecognizer.supportedLocales().isNotEmpty()

    /** Whether the user has allowed both things dictation needs: the microphone and speech recognition. */
    fun isAllowed(): Boolean =
        AVAudioSession.sharedInstance().recordPermission == AVAudioSessionRecordPermissionGranted &&
            SFSpeechRecognizer.authorizationStatus() == SFSpeechRecognizerAuthorizationStatus.SFSpeechRecognizerAuthorizationStatusAuthorized

    actual fun startListening(languageTag: String, onResult: (DictationResult) -> Unit): Listening {
        fun refused(text: String): Listening {
            onResult(DictationResult.Error(text))
            return object : Listening {
                override fun stop() = Unit
                override fun close() = Unit
            }
        }
        val recognizer = SFSpeechRecognizer(locale = NSLocale(localeIdentifier = languageTag))
        if (!recognizer.available) return refused(L10n.str(R.string.speech_recognition_isnt_available_device))
        if (!isAllowed()) return refused(L10n.str(R.string.microphone_permission_missing))
        return Dictation(recognizer, onResult).also { it.start() }
    }

    private class Dictation(private val recognizer: SFSpeechRecognizer, private val onResult: (DictationResult) -> Unit) : Listening {
        private val scope = MainScope()
        private val engine = AVAudioEngine()
        private val request = SFSpeechAudioBufferRecognitionRequest()
        private var task: SFSpeechRecognitionTask? = null
        private var pause: Job? = null
        private var heard = ""
        private var listening = false
        private var answered = false

        fun start() {
            val session = AVAudioSession.sharedInstance()
            session.setCategory(AVAudioSessionCategoryRecord, AVAudioSessionModeMeasurement, 0u, null)
            session.setActive(true, null)
            request.shouldReportPartialResults = true
            if (recognizer.supportsOnDeviceRecognition) request.requiresOnDeviceRecognition = true
            val microphone = engine.inputNode
            microphone.installTapOnBus(0u, 1024u, microphone.outputFormatForBus(0u)) { buffer, _ -> buffer?.let { request.appendAudioPCMBuffer(it) } }
            engine.prepare()
            listening = true
            if (!engine.startAndReturnError(null)) return answer(DictationResult.Error(L10n.str(R.string.couldnt_start_microphone)))
            task = recognizer.recognitionTaskWithRequest(request) { result, error ->
                // It answers on a thread of its own.
                dispatch_async(dispatch_get_main_queue()) {
                    if (result != null) {
                        heard = result.bestTranscription.formattedString
                        if (result.final) answer(said()) else endAfter(PAUSE)
                    } else if (error != null) {
                        answer(said())
                    }
                }
            }
            endAfter(NOTHING_SAID)
        }

        private fun said(): DictationResult =
            if (heard.isBlank()) DictationResult.Error(L10n.str(R.string.no_speech_detected), isSilence = true) else DictationResult.Success(heard)

        /** Without more words in [time], what was said is all there is. */
        private fun endAfter(time: Duration) {
            pause?.cancel()
            pause = scope.launch {
                delay(time)
                stop()
            }
        }

        override fun stop() {
            if (!listening) return
            free()
            // The recognizer answers with what it has; if it has nothing, it may never answer.
            request.endAudio()
            if (heard.isBlank()) return answer(said())
            scope.launch {
                delay(LAST_WORD)
                answer(said())
            }
        }

        override fun close() {
            answered = true
            task?.cancel()
            free()
        }

        private fun answer(result: DictationResult) {
            free()
            if (answered) return
            answered = true
            task?.finish()
            onResult(result)
        }

        /** Lets go of the microphone, so that sounds and the reading aloud work again. */
        private fun free() {
            pause?.cancel()
            if (!listening) return
            listening = false
            engine.stop()
            engine.inputNode.removeTapOnBus(0u)
            AVAudioSession.sharedInstance().setActive(false, AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation, null)
        }
    }
}
