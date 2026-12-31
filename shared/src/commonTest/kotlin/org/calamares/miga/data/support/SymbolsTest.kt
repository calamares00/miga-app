package org.calamares.miga.data.support

import kotlin.test.Test
import kotlin.test.assertEquals

class SymbolsTest {

    @Test
    fun `emoji and symbols go from both ends`() {
        assertEquals("3 huevos", "🥚 3 huevos 🥚🌿".trimSymbolsStart().trimSymbolsEnd())
        assertEquals("½ cebolla", "▪ ½ cebolla —".trimSymbolsStart().trimSymbolsEnd())
        assertEquals("(Sopa)", "🍅 (Sopa) 😋".trimSymbolsStart("(").trimSymbolsEnd(")"))
        assertEquals("", "🥚✨".trimSymbolsStart())
        assertEquals("", "🥚✨".trimSymbolsEnd())
    }

    @Test
    fun `letters written with special characters stay`() {
        assertEquals("𝐓𝐀𝐑𝐓𝐀", "🍎 𝐓𝐀𝐑𝐓𝐀 🍎".trimSymbolsStart().trimSymbolsEnd())
    }

    @Test
    fun `symbols become one space`() {
        assertEquals("pan de ajo y queso", "pan 🥖🧄 de ajo & y - queso".symbolsToSpaces())
    }
}
