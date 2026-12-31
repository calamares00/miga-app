package org.calamares.miga.data.search

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PostAudioPromptTest {

    @Test
    fun `the prompt has the caption and, when transcribed, what is said`() {
        val post = SocialPost("Salmón a la naranja", null, "@cocina", "https://www.instagram.com/cocina/reel/X/", "Instagram")
        val transcribed = buildPostAudioPrompt(post, "Ponemos 200 gramos de salmón")
        assertTrue(transcribed.contains("Ponemos 200 gramos de salmón"))
        assertTrue(transcribed.contains("Salmón a la naranja"))
        assertTrue(transcribed.contains("https://www.instagram.com/cocina/reel/X/"))
        val listened = buildPostAudioPrompt(post, null)
        assertTrue(listened.contains("audio of the video is attached"))
        assertFalse(listened.contains("Transcript"))
    }
}
