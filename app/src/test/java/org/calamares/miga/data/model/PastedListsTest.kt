package org.calamares.miga.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PastedListsTest {

    @Test
    fun `markers are removed but quantities kept`() {
        val text = "- 200 g harina\n• 3 huevos\n\n1. 1.5 kg patatas\n2) Sal\nPaso 3: Hornear"
        assertEquals(listOf("200 g harina", "3 huevos", "1.5 kg patatas", "Sal", "Hornear"), PastedLists.lines(text))
    }

    @Test
    fun `typing Enter is not a paste`() {
        assertNull(PastedLists.pastedLines("Bate los huevos", "Bate los huevos\n"))
        assertNull(PastedLists.pastedLines("", "Una sola línea pegada"))
        assertEquals(listOf("Bate los huevos", "Añade el azúcar"), PastedLists.pastedLines("", "1. Bate los huevos\n2. Añade el azúcar"))
    }

    @Test
    fun `ingredient lines are split into quantity, unit and name`() {
        assertEquals(ParsedShoppingEntry("harina", 200.0, "g"), PastedLists.ingredient("200 g de harina"))
        assertEquals(ParsedShoppingEntry("huevos", 3.0, null), PastedLists.ingredient("3 huevos"))
        assertEquals(ParsedShoppingEntry("Sal al gusto", null, null), PastedLists.ingredient("Sal al gusto"))
    }

    @Test
    fun `ingredient lines as recipe blogs write them`() {
        // Seen importing cocinaconcoqui.com: abbreviations, ranges, parts and odd spaces.
        assertEquals(ParsedShoppingEntry("azúcar", 1.0, "cucharada"), PastedLists.ingredient("1cs de azúcar"))
        assertEquals(ParsedShoppingEntry("mayonesa", 2.0, "cucharada"), PastedLists.ingredient("2 cs de mayonesa"))
        assertEquals(ParsedShoppingEntry("sal", 0.5, "cucharadita"), PastedLists.ingredient("1/2 cdta de sal"))
        assertEquals(ParsedShoppingEntry("mermelada (la que más te guste)", 3.0, "cucharada"), PastedLists.ingredient("3-4 cs de mermelada (la que más te guste)"))
        assertEquals(ParsedShoppingEntry("champiñones", 5.0, null), PastedLists.ingredient("5-6 champiñones"))
        assertEquals(ParsedShoppingEntry("calabacín", 1.0 / 3, null), PastedLists.ingredient("1/3 de calabacín"))
        assertEquals(ParsedShoppingEntry("col (aprox. 225 g)", 0.125, null), PastedLists.ingredient("⅛\u00A0de col (aprox. 225 g)"))
        assertEquals(ParsedShoppingEntry("huevos", 2.0, null), PastedLists.ingredient("2\u00A0huevos"))
        assertEquals(ParsedShoppingEntry("salsa de soja", 2.0, "cucharada"), PastedLists.ingredient("\u20602 cs de salsa de soja"))
        assertEquals(ParsedShoppingEntry("col china", 1.5, "kg"), PastedLists.ingredient("1 kg y medio de col china"))
        assertEquals(ParsedShoppingEntry("canela", 1.5, "cucharadita"), PastedLists.ingredient("1cp y 1/2 de canela"))
        assertEquals(ParsedShoppingEntry("té matcha en polvo", 1.5, "cucharadita"), PastedLists.ingredient("1 cp y ½ de té matcha en polvo"))
        assertEquals(ParsedShoppingEntry("sal (9g)", 1.5, "cucharadita"), PastedLists.ingredient("1cp y media de sal (9g)"))
        assertEquals(ParsedShoppingEntry("levadura seca de panadería", 6.0, "g"), PastedLists.ingredient("~6 g de levadura seca de panadería"))
        // A number glued to a word that is not a unit is still part of the name.
        assertEquals(ParsedShoppingEntry("7up", null, null), PastedLists.ingredient("7up"))
    }
}
