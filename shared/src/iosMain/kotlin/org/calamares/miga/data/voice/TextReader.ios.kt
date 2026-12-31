package org.calamares.miga.data.voice

import org.calamares.miga.L10n
import org.calamares.miga.systemCountry
import platform.AVFAudio.AVSpeechBoundary
import platform.AVFAudio.AVSpeechSynthesisVoice
import platform.AVFAudio.AVSpeechSynthesizer
import platform.AVFAudio.AVSpeechUtterance
import platform.Foundation.NSLocale
import platform.Foundation.NSLocaleIdentifier

actual class TextReader actual constructor(onReady: (List<ReadingVoice>) -> Unit) {
    private val synthesizer = AVSpeechSynthesizer()
    private var voice: AVSpeechSynthesisVoice? = defaultVoice()

    init {
        val locale = NSLocale(L10n.language)
        onReady(
            AVSpeechSynthesisVoice.speechVoices().filterIsInstance<AVSpeechSynthesisVoice>()
                .filter { languageOf(it) == "es" || languageOf(it) == "en" }
                .sortedWith(compareBy({ languageOf(it) != L10n.language }, { it.language }, { it.name }))
                .map { voice ->
                    val place = locale.displayNameForKey(NSLocaleIdentifier, voice.language) ?: voice.language
                    ReadingVoice(voice.identifier, languageOf(voice), place.replaceFirstChar { it.uppercase() }, needsNetwork = false)
                }
        )
    }

    actual val isSpeaking: Boolean get() = synthesizer.isSpeaking()

    actual fun use(voiceName: String?) {
        voice = voiceName?.let { AVSpeechSynthesisVoice.voiceWithIdentifier(it) } ?: defaultVoice()
    }

    actual fun speak(text: String) {
        stop()
        synthesizer.speakUtterance(AVSpeechUtterance.speechUtteranceWithString(text).also { it.voice = voice })
    }

    actual fun stop() {
        synthesizer.stopSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate)
    }

    actual fun close() = stop()

    private fun languageOf(voice: AVSpeechSynthesisVoice) = voice.language.substringBefore('-')

    /** The one of the phone's country, when there is one for the app's language. */
    private fun defaultVoice(): AVSpeechSynthesisVoice? =
        systemCountry()?.let { AVSpeechSynthesisVoice.voiceWithLanguage("${L10n.language}-$it") } ?: AVSpeechSynthesisVoice.voiceWithLanguage(L10n.language)
}
