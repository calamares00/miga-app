package org.calamares.miga.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ReadableQuantityTest {
    @Test
    fun `halves and quarters as fractions, other decimals with the language's separator`() {
        assertEquals("½", readableQuantity(0.5, "es"))
        assertEquals("1½", readableQuantity(1.5, "es"))
        assertEquals("¼", readableQuantity(0.25, "en"))
        assertEquals("2¾", readableQuantity(2.75, "es"))
        assertEquals("1,2", readableQuantity(1.2, "es"))
        assertEquals("1.2", readableQuantity(1.2, "en"))
        assertEquals("400", readableQuantity(400.0, "es"))
    }

    @Test
    fun `an ingredient for reading in the recipe`() {
        assertEquals("½ vaso de vino tinto", formatIngredientText("vino tinto", 0.5, "vaso", language = "es", forReading = true))
        assertEquals("1,5 kg de patatas".replace("1,5", "1½"), formatIngredientText("patatas", 1.5, "kg", language = "es", forReading = true))
        assertEquals("0.5 vaso de vino tinto", formatIngredientText("vino tinto", 0.5, "vaso", language = "es"))
        assertEquals("2 tazas de harina", formatIngredientText("harina", 2.0, "taza", language = "es", forReading = true))
    }

    @Test
    fun `thirds and eighths are fractions however they were rounded`() {
        for (third in listOf(0.33, 0.333, 1.0 / 3)) assertEquals("⅓", readableQuantity(third, "es", "taza"))
        for (thirds in listOf(0.66, 0.67, 2.0 / 3)) assertEquals("⅔", readableQuantity(thirds, "es", "taza"))
        for (eighth in listOf(0.125, 0.13)) assertEquals("⅛", readableQuantity(eighth, "es", "cucharadita"))
        assertEquals("1⅓", readableQuantity(4.0 / 3, "en", "cup"))
        assertEquals("⅜", readableQuantity(0.375, "en", "cup"))
        assertEquals("⅔", readableQuantity(2.0 / 3, "es"))
    }

    @Test
    fun `metric units keep decimals for thirds and eighths`() {
        assertEquals("1,33", readableQuantity(1.33, "es", "kg"))
        assertEquals("0,13", readableQuantity(0.125, "es", "l"))
        assertEquals("33,33", readableQuantity(100.0 / 3, "es", "g"))
        assertEquals("1½", readableQuantity(1.5, "es", "kg"))
    }

    @Test
    fun `other decimals and whole numbers stay as they are`() {
        assertEquals("0,1", readableQuantity(0.1, "es", "cucharadita"))
        assertEquals("0,3", readableQuantity(0.3, "es", "taza"))
        assertEquals("1", readableQuantity(0.999, "es", "taza"))
    }

    @Test
    fun `an ingredient shows its fraction with the unit in singular`() {
        assertEquals("⅛ cucharadita de canela", formatIngredientText("canela", 0.125, "cucharadita", language = "es", forReading = true))
        assertEquals("¼ cucharadita de canela", formatIngredientText("canela", 0.125, "cucharadita", 2.0, "es", forReading = true))
        assertEquals("0.13 cucharadita de canela", formatIngredientText("canela", 0.125, "cucharadita", language = "es"))
    }
}
