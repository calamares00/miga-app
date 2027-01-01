package org.calamares.miga.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The privacy policy and the help the app carries in its assets. */
class BundledDocumentsTest {

    private fun asset(name: String) = File("src/main/assets/docs/$name").readText()

    @Test
    fun `the privacy policy in the app is the one published in the repository`() {
        assertEquals(File("../PRIVACY.md").readText(), asset("privacy-es.md"))
    }

    @Test
    fun `both languages have the same documents and help topics`() {
        for (document in listOf("privacy", "help")) {
            val spanish = MarkdownDocument.sections(asset("$document-es.md"))
            val english = MarkdownDocument.sections(asset("$document-en.md"))
            assertEquals(document, spanish.size, english.size)
            assertEquals(document, spanish.map { it.title.endsWith("{ai}") }, english.map { it.title.endsWith("{ai}") })
        }
        assertTrue(MarkdownDocument.sections(asset("help-es.md")).all { it.title.isNotBlank() && it.blocks.isNotEmpty() })
    }
}
