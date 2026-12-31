package org.calamares.miga.data.voice

import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import java.util.Locale
import org.calamares.miga.L10n
import org.calamares.miga.data.local.AppContext

actual class TextReader actual constructor(private val onReady: (List<ReadingVoice>) -> Unit) {
    private var ready = false
    private var voiceName: String? = null
    private val engine: TextToSpeech = TextToSpeech(AppContext.app) { status -> if (status == TextToSpeech.SUCCESS) start() }

    actual val isSpeaking: Boolean get() = engine.isSpeaking

    // The engine answers later, never inside its constructor.
    private fun start() {
        ready = true
        use(voiceName)
        onReady(
            voices().filter { it.locale.language == "es" || it.locale.language == "en" }
                .sortedWith(compareBy({ it.locale.language != L10n.language }, { it.locale.toString() }, { it.isNetworkConnectionRequired }, { it.name }))
                .map { voice ->
                    val place = voice.locale.getDisplayName(appLocale()).replaceFirstChar { it.uppercase() }
                    ReadingVoice(voice.name, voice.locale.language, place, voice.isNetworkConnectionRequired)
                }
        )
    }

    // Some engines give null instead of an empty list.
    private fun voices(): List<Voice> = runCatching { engine.voices }.getOrNull().orEmpty().toList()

    actual fun use(voiceName: String?) {
        this.voiceName = voiceName
        if (!ready) return
        val voice = voiceName?.let { name -> voices().firstOrNull { it.name == name } }
        if (voice != null) engine.setVoice(voice) else engine.setLanguage(appLocale())
    }

    actual fun speak(text: String) {
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "miga")
    }

    actual fun stop() {
        engine.stop()
    }

    actual fun close() {
        engine.stop()
        engine.shutdown()
    }

    /** With the phone's country when it speaks the app's language. */
    private fun appLocale(): Locale = Locale.getDefault().takeIf { it.language == L10n.language } ?: Locale.forLanguageTag(L10n.language)
}
