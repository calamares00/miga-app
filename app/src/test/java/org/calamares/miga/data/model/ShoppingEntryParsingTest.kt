package org.calamares.miga.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShoppingEntryParsingTest {

    private fun single(text: String) = ShoppingEntryParser.parse(text).single()

    @Test
    fun `plain name has no quantity or unit`() {
        assertEquals(ParsedShoppingEntry("Leche", null, null), single("leche"))
    }

    @Test
    fun `quantity and unit are detected and de is dropped`() {
        assertEquals(ParsedShoppingEntry("Tomates", 2.0, "kg"), single("2 kg de tomates"))
    }

    @Test
    fun `unit attached to the number and aliases are normalized`() {
        assertEquals(ParsedShoppingEntry("Harina", 500.0, "g"), single("500gr harina"))
        assertEquals(ParsedShoppingEntry("Aceite", 2.0, "l"), single("2 litros aceite"))
    }

    @Test
    fun `quantity without unit keeps the rest as name`() {
        assertEquals(ParsedShoppingEntry("Huevos", 3.0, null), single("3 huevos"))
    }

    @Test
    fun `decimal comma is a number and not a separator`() {
        assertEquals(ParsedShoppingEntry("Queso", 1.5, "kg"), single("1,5 kg queso"))
    }

    @Test
    fun `fractions are supported`() {
        assertEquals(ParsedShoppingEntry("Cebolla", 0.5, null), single("1/2 cebolla"))
        assertEquals(ParsedShoppingEntry("Sandía", 0.5, null), single("½ sandía"))
    }

    @Test
    fun `number glued to a non-unit word is part of the name`() {
        assertEquals(ParsedShoppingEntry("7up", null, null), single("7up"))
    }

    @Test
    fun `commas semicolons and newlines separate entries`() {
        val result = ShoppingEntryParser.parse("leche, 2 kg tomates;pan\n3 huevos")
        assertEquals(listOf("Leche", "Tomates", "Pan", "Huevos"), result.map { it.name })
        assertEquals(2.0, result[1].quantity)
    }

    @Test
    fun `and only separates when requested`() {
        assertEquals(1, ShoppingEntryParser.parse("sal y pimienta").size)
        assertEquals(listOf("Sal", "Pimienta"), ShoppingEntryParser.parse("sal y pimienta", splitOnY = true).map { it.name })
    }

    @Test
    fun `blank input gives no entries`() {
        assertEquals(0, ShoppingEntryParser.parse("  , ;\n ").size)
    }

    @Test
    fun `lone number stays as name`() {
        assertNull(single("3").quantity)
    }

    @Test
    fun `english units and words`() {
        assertEquals(ParsedShoppingEntry("Tomatoes", 2.0, "kg"), ShoppingEntryParser.parse("2 kg of tomatoes").single())
        assertEquals(ParsedShoppingEntry("Flour", 1.0, "lb"), ShoppingEntryParser.parse("1 lb flour").single())
        assertEquals(ParsedShoppingEntry("Eggs", 1.0, "dozen"), ShoppingEntryParser.parse("a dozen eggs").single())
        assertEquals(listOf("Milk", "Bread"), ShoppingEntryParser.parse("milk and bread", splitOnY = true).map { it.name })
    }

    @Test
    fun `spanish word numbers with unit`() {
        assertEquals(ParsedShoppingEntry("Tomates", 2.0, "kg"), ShoppingEntryParser.parse("dos kilos de tomates").single())
        assertEquals(ParsedShoppingEntry("Lechuga", null, null), ShoppingEntryParser.parse("una lechuga").single())
    }

    @Test
    fun `parseLine for recipes keeps the name as written`() {
        assertEquals(ParsedShoppingEntry("harina", 200.0, "g"), ShoppingEntryParser.parseLine("200 g de harina"))
    }

    @Test
    fun `names start with a capital letter and keep the rest`() {
        assertEquals("Leche de avena", single("leche de avena").name)
        assertEquals("Coca-Cola", single("Coca-Cola").name)
        assertEquals("7up", single("7up").name)
    }

    @Test
    fun `dictation punctuation and extra spaces are removed`() {
        assertEquals(ParsedShoppingEntry("Pan de molde", null, null), single("  pan   de molde. "))
    }

    @Test
    fun `quantity after the name`() {
        assertEquals(ParsedShoppingEntry("Tomates", 2.0, "kg"), single("tomates 2 kg"))
        assertEquals(ParsedShoppingEntry("Leche", 1.5, "l"), single("leche 1,5 litros"))
        assertEquals(ParsedShoppingEntry("Harina", 500.0, "g"), single("harina 500g"))
        assertEquals(ParsedShoppingEntry("Huevos", 12.0, null), single("huevos x12"))
        assertEquals(ParsedShoppingEntry("Leche", 2.0, null), single("leche x 2"))
    }

    @Test
    fun `trailing number without a unit stays in the name`() {
        assertEquals(ParsedShoppingEntry("Cerveza 0,0", null, null), single("cerveza 0,0"))
        assertEquals(ParsedShoppingEntry("Cerveza 5 estrellas", null, null), single("cerveza 5 estrellas"))
    }

    @Test
    fun `a unit without a number is one of it`() {
        assertEquals(ParsedShoppingEntry("Tomates", 1.0, "kg"), single("kilo de tomates"))
        assertEquals(ParsedShoppingEntry("Huevos", 1.0, "docena"), single("docena de huevos"))
        assertEquals(ParsedShoppingEntry("Tomates", 1.0, "kg"), single("un kilo de tomates"))
    }

    @Test
    fun `word numbers without a unit`() {
        assertEquals(ParsedShoppingEntry("Tomates", 2.0, null), single("dos tomates"))
        assertEquals(ParsedShoppingEntry("Huevos", 12.0, null), single("doce huevos"))
        assertEquals(ParsedShoppingEntry("Sandía", 0.5, null), single("media sandía"))
        assertEquals(ParsedShoppingEntry("Lettuce", null, null), single("a lettuce"))
    }

    @Test
    fun `large grams and millilitres go up a unit`() {
        assertEquals(ParsedShoppingEntry("Harina", 1.5, "kg"), single("1500 g de harina"))
        assertEquals(ParsedShoppingEntry("Leche", 2.0, "l"), single("2000 ml leche"))
        assertEquals(ParsedShoppingEntry("Harina", 500.0, "g"), single("500 g harina"))
    }

    @Test
    fun `dictated sentence reads tidy`() {
        val result = ShoppingEntryParser.parse("un kilo de tomates, dos litros de leche y pan.", splitOnY = true)
        assertEquals(
            listOf(ParsedShoppingEntry("Tomates", 1.0, "kg"), ParsedShoppingEntry("Leche", 2.0, "l"), ParsedShoppingEntry("Pan", null, null)),
            result
        )
    }
}
