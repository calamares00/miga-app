package org.calamares.miga.data.ideas

import kotlinx.coroutines.runBlocking
import org.calamares.miga.data.sync.OnlineQuery
import org.calamares.miga.data.sync.OnlineRecipePageDto
import org.calamares.miga.data.sync.OnlineRecipeSummaryDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Locale
import kotlin.random.Random

class OnlineIdeasTest {

    private fun row(uid: String, category: String? = null) = OnlineRecipeSummaryDto(uid = uid, bookUid = "b", name = uid, categoryName = category)

    private val bookCategories = listOf("Arroces", "Arroces y Pastas", "Carnes", "Carnes y Embutidos", "Legumbres", "Pescados y mariscos", "Postres")

    /** A server with [rows], searching as miga-server does: every word in the name. */
    private class FakeServer(val rows: List<OnlineRecipeSummaryDto>) {
        fun page(query: OnlineQuery, offset: Int, limit: Int): OnlineRecipePageDto {
            val words = query.text.split(" ").filter { it.isNotEmpty() }
            val found = rows.filter { row -> words.all { it in row.name } && (query.categories.isEmpty() || row.categoryName in query.categories) }
            return OnlineRecipePageDto(found.size, offset, limit, recipes = found.drop(offset).take(limit))
        }
    }

    @Test
    fun `the words of the question are searched together and one by one`() {
        val searches = onlineIdeasSearches("¿Qué puedo hacer con calabacines y lentejas?", null, emptyList())
        assertEquals(listOf("calabacin lenteja", "calabacin", "lenteja", ""), searches.map { it.query.text })
    }

    @Test
    fun `a question without anything to look for searches everything`() {
        assertEquals(listOf(""), onlineIdeasSearches("¿Qué puedo cenar hoy?", null, emptyList()).map { it.query.text })
    }

    @Test
    fun `options become categories and conditions`() {
        val filters = IdeasFilters(meal = IdeasMeal.DINNER, styles = setOf(IdeasStyle.QUICK, IdeasStyle.GLUTEN_FREE), dishes = setOf(IdeasDish.RICE), utensils = listOf("Airfryer"))
        val searches = onlineIdeasSearches("", filters, bookCategories)
        assertEquals(listOf("airfryer", "freidora aire", "", ""), searches.map { it.query.text })
        assertEquals(setOf("Arroces", "Arroces y Pastas"), searches[2].query.categories)
        assertTrue(searches.all { it.query.maxMinutes == 30 && it.query.without == setOf("GLUTEN") })
    }

    @Test
    fun `vegetarian leaves out the meat and fish categories`() {
        val categories = onlineIdeasSearches("", IdeasFilters(meal = IdeasMeal.LUNCH, styles = setOf(IdeasStyle.VEGETARIAN)), bookCategories).flatMap { it.query.categories }
        assertTrue("Legumbres" in categories)
        assertTrue("Carnes" !in categories && "Pescados y mariscos" !in categories)
    }

    @Test
    fun `a rare ingredient is found in a large book and marked`() = runBlocking {
        val server = FakeServer((1..5000).map { row("receta %04d".format(it)) } + row("zz con calabacin"))
        val found = findOnlineIdeas("algo con calabacín", null, emptyList(), 150, Random(1)) { q, o, l -> server.page(q, o, l) }!!
        assertEquals(setOf("calabacin"), found.single { it.summary.uid == "zz con calabacin" }.matches)
        assertTrue(found.size <= 150)
        assertEquals(found.size, found.distinctBy { it.summary.uid }.size)
    }

    @Test
    fun `without a request the sample covers the whole list`() = runBlocking {
        val server = FakeServer((0 until 5000).map { row("receta %04d".format(it)) })
        val found = findOnlineIdeas("", IdeasFilters(styles = setOf(IdeasStyle.SEASONAL)), emptyList(), 150, Random(1)) { q, o, l -> server.page(q, o, l) }!!
        val numbers = found.map { it.summary.name.takeLast(4).toInt() }
        assertTrue(numbers.any { it < 1000 } && numbers.any { it > 3000 })
    }

    @Test
    fun `no connection gives null after one try`() = runBlocking {
        var calls = 0
        assertNull(findOnlineIdeas("pollo", null, emptyList(), 150) { _, _, _ -> calls++; null })
        assertEquals(1, calls)
    }

    @Test
    fun `offsets stay inside the list`() {
        for (total in listOf(0, 40, 41, 100, 161, 5000)) {
            val offsets = spreadOffsets(total, 3, Random(3))
            assertTrue(offsets.all { it in 40 until total })
            assertEquals(offsets.distinct(), offsets)
        }
    }

    @Test
    fun `online recipes are in the prompt and can be linked`() {
        val online = OnlineIdeaRecipe(
            FIRST_ONLINE_IDEA_ID, 1, 1,
            row("Lasaña", "Pastas").copy(totalTimeMinutes = 50, allergens = listOf("GLUTEN", "TREE_NUTS")),
            isFavorite = true, matches = setOf("calabacin")
        )
        val prompt = buildIdeasPrompt(emptyList(), "calabacín", null, emptyList(), LocalDate.of(2026, 10, 7), Locale.forLanguageTag("es-ES"), listOf(online))
        assertTrue(prompt.contains("RECIPE LIBRARY (1 recipes)"))
        assertTrue(prompt.contains("1000000 | Lasaña | online | category: Pastas | 50 min | favourite | has: calabacin | allergens: gluten, tree nuts"))
        val answer = IdeasAnswerDto(text = "Prueba [[1000000]]", sections = listOf(IdeaSectionDto("Hoy", listOf(IdeaRecipeDto(1000000)))))
            .toAnswer(mapOf(online.id to online.summary.name))
        assertEquals("Prueba [[1000000]]", answer.text)
        assertEquals(listOf(online.id), answer.recipeIds)
    }
}
