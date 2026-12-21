package org.calamares.miga.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.calamares.miga.data.allergens.Allergen
import org.calamares.miga.data.model.Difficulty
import org.calamares.miga.data.model.RecipeFilter
import org.junit.Test

/** The query strings of the online books API (miga-server 1.10.0) and its paging. */
class OnlineQueryTest {

    @Test
    fun `no filters give only the paging`() {
        assertEquals("", OnlineQuery().toQueryString())
        assertEquals("offset=0&limit=50", OnlineQuery().toQueryString(0, ONLINE_PAGE_SIZE))
    }

    @Test
    fun `grouping is asked for only when wanted, and is not a filter`() {
        assertEquals("group=category&offset=0", OnlineQuery(byCategory = true).toQueryString(0))
        assertFalse(OnlineQuery(byCategory = true).hasFilters)
    }

    @Test
    fun `words, repeated filters and accents are encoded`() {
        val query = OnlineQuery(
            text = "  arroz con  leche ",
            categories = setOf("Postres", "Arroces y paellas"),
            difficulties = setOf("HARD", "EASY"),
            maxMinutes = 45,
            health = setOf("GREEN"),
            tags = setOf("Navidad"),
            countries = setOf("ES")
        )
        assertEquals(
            "q=arroz%20con%20%20leche&category=Arroces%20y%20paellas&category=Postres&difficulty=EASY&difficulty=HARD" +
                "&maxMinutes=45&health=GREEN&tag=Navidad&country=ES&offset=100&limit=50",
            query.toQueryString(100, 50)
        )
        assertEquals("category=Caf%C3%A9s%20%26%20t%C3%A9s", OnlineQuery(categories = setOf("Cafés & tés")).toQueryString())
    }

    @Test
    fun `an empty category means without one`() {
        assertEquals("category=", OnlineQuery(categories = setOf("")).toQueryString())
    }

    @Test
    fun `may contain only travels with allergens to leave out`() {
        assertEquals("", OnlineQuery(mayContain = true).toQueryString())
        assertEquals("without=GLUTEN&without=MILK&mayContain=true", OnlineQuery(without = setOf("MILK", "GLUTEN"), mayContain = true).toQueryString())
        assertEquals("without=EGGS", OnlineQuery(without = setOf("EGGS")).toQueryString())
    }

    @Test
    fun `paging is kept within the server's limits`() {
        assertEquals("offset=0&limit=200", OnlineQuery().toQueryString(-5, 1000))
        assertEquals("offset=0&limit=1", OnlineQuery().toQueryString(0, 0))
        assertEquals("book=a&book=b", OnlineQuery(books = setOf("b", "a")).toQueryString())
    }

    @Test
    fun `filters besides the text`() {
        assertFalse(OnlineQuery(text = "tortilla").hasFilters)
        assertTrue(OnlineQuery(maxMinutes = 30).hasFilters)
        assertTrue(OnlineQuery(without = setOf("SOY")).hasFilters)
    }

    @Test
    fun `the next page starts after the rows received, until the total`() {
        fun page(offset: Int, rows: Int, total: Int) =
            OnlineRecipePageDto(total, offset, 50, 1, List(rows) { OnlineRecipeSummaryDto(uid = "r${offset + it}", bookUid = "b", name = "R", updatedAt = 0, revision = 0) })
        assertEquals(50, page(0, 50, 120).nextOffset())
        assertEquals(100, page(50, 50, 120).nextOffset())
        assertNull(page(100, 20, 120).nextOffset())
        assertNull(page(0, 0, 0).nextOffset())
        // Fewer rows than the limit before the total (the content changed): ask from there.
        assertEquals(30, page(0, 30, 120).nextOffset())
    }

    @Test
    fun `photo paths carry the size and the version`() {
        assertEquals("/sync/recipes/r1/photos/p1?w=320&v=99", onlinePhotoPath("r1", "p1", OnlinePhotoSize.THUMBNAIL, 99))
        assertEquals("/sync/recipes/r1/photos/p1?w=1080", onlinePhotoPath("r1", "p1", OnlinePhotoSize.FULL, null))
    }

    @Test
    fun `the app's search looks in online books only with text and conditions the server knows`() {
        assertNull(RecipeFilter().toOnlineQuery())
        assertNull(RecipeFilter(query = "a").toOnlineQuery())
        assertNull(RecipeFilter(query = "arroz", onlyFavorites = true).toOnlineQuery())
        assertNull(RecipeFilter(query = "arroz", utensils = setOf("Horno")).toOnlineQuery())
        assertNull(RecipeFilter(query = "arroz", onlyCooked = true).toOnlineQuery())

        val query = RecipeFilter(
            query = " arroz ", categoryNames = setOf("Arroces"), difficulties = setOf(Difficulty.EASY),
            withoutAllergens = setOf(Allergen.MILK), tags = setOf("Verano"), origins = setOf("ES"), maxMinutes = 30
        ).toOnlineQuery()
        assertEquals(
            OnlineQuery("arroz", setOf("Arroces"), setOf("EASY"), 30, emptySet(), setOf("MILK"), false, setOf("Verano"), setOf("ES")),
            query
        )
    }

    @Test
    fun `for coeliacs leaves out gluten and keeps may contain unless other allergens are left out`() {
        val coeliac = RecipeFilter(query = "pan", coeliacFriendly = true).toOnlineQuery()!!
        assertEquals(setOf("GLUTEN"), coeliac.without)
        assertTrue(coeliac.mayContain)
        val strict = RecipeFilter(query = "pan", coeliacFriendly = true, withoutAllergens = setOf(Allergen.EGGS)).toOnlineQuery()!!
        assertEquals(setOf("EGGS", "GLUTEN"), strict.without)
        assertFalse(strict.mayContain)
    }
}
