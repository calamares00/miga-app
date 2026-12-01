package org.calamares.miga.data.model

import org.calamares.miga.data.model.ShoppingMerge.Decision
import org.calamares.miga.data.model.ShoppingMerge.Row
import org.junit.Assert.assertEquals
import org.junit.Test

class ShoppingMergeTest {

    @Test
    fun `a new name gets its own row`() {
        assertEquals(Decision.Insert, ShoppingMerge.decide(emptyList(), 2.0, "kg"))
    }

    @Test
    fun `an amount goes to the row that has none`() {
        assertEquals(Decision.SetAmount(1, 2.0, "kg"), ShoppingMerge.decide(listOf(Row(1, null, null)), 2.0, "kg"))
    }

    @Test
    fun `without an amount it is not repeated`() {
        assertEquals(Decision.Nothing, ShoppingMerge.decide(listOf(Row(1, 2.0, "kg")), null, null))
        assertEquals(Decision.Nothing, ShoppingMerge.decide(listOf(Row(1, null, null)), null, null))
    }

    @Test
    fun `the same unit adds up and another unit is a row of its own`() {
        assertEquals(Decision.Add(1, 3.0), ShoppingMerge.decide(listOf(Row(1, 1.0, "kg")), 2.0, "kg"))
        assertEquals(Decision.Insert, ShoppingMerge.decide(listOf(Row(1, 1.0, "bote")), 500.0, "g"))
    }
}
