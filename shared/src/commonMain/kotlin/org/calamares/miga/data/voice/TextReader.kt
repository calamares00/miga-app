package org.calamares.miga.data.voice

/**
 * A voice of the phone to read aloud. [name] is what the system calls it, not made for people;
 * [place] is its language and country in the app's language ("Spanish (Mexico)").
 */
data class ReadingVoice(val name: String, val language: String, val place: String, val needsNetwork: Boolean)

/** Reads aloud with the phone's voices. [onReady] is called when it can, with the voices in Spanish and English. */
expect class TextReader(onReady: (List<ReadingVoice>) -> Unit = {}) {
    val isSpeaking: Boolean

    /** The voice with this name, or the app language's when it is null or the phone no longer has it. */
    fun use(voiceName: String?)

    /** Whatever was being read is cut short. */
    fun speak(text: String)

    fun stop()

    /** Not to be used again after this. */
    fun close()
}
