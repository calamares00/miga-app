package org.calamares.miga.data.repository

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.calamares.miga.data.local.AppDatabase
import org.calamares.miga.data.local.AppFiles
import org.calamares.miga.data.local.savePhoto
import org.calamares.miga.data.local.withTransaction
import org.calamares.miga.data.model.Difficulty
import org.calamares.miga.data.model.Ingredient
import org.calamares.miga.data.model.IngredientGroup
import org.calamares.miga.data.model.RecipeDraft
import org.calamares.miga.data.model.RecipePhoto

/** The same repositories as on Android, on an iPhone's database and files. Their rules are tested in the app. */
class RepositoryTest {
    private val db = Room.inMemoryDatabaseBuilder<AppDatabase>().setDriver(BundledSQLiteDriver()).build()
    private val repository = RecipeRepository(db)

    @AfterTest
    fun close() = db.close()

    private suspend fun saveRecipe(bookId: Long, photo: String) = repository.saveRecipe(
        RecipeDraft(
            recipeBookId = bookId, name = "Lentejas", categoryName = "Legumbres", difficulty = Difficulty.EASY,
            prepTimeMinutes = 10, cookTimeMinutes = 40, servings = 4, notes = "", source = "", isFavorite = false,
            photos = listOf(RecipePhoto(photo, true)), stepGroups = emptyList(), tagNames = listOf("cuchara"), utensilNames = emptyList(),
            ingredientGroups = listOf(IngredientGroup(null, listOf(Ingredient("lentejas", 300.0, "g"))))
        )
    )

    @Test
    fun `a recipe is saved and copied and deleted with its photo`() = runBlocking {
        val photo = assertNotNull(AppFiles.savePhoto(byteArrayOf(1, 2, 3)))
        val home = repository.books.getOrCreateRecipeBookIdByName("Casa")
        val other = repository.books.getOrCreateRecipeBookIdByName("Otro")
        val id = saveRecipe(home, photo)

        val saved = assertNotNull(repository.observeRecipe(id).first())
        assertEquals("Legumbres", saved.categoryName)
        assertEquals("lentejas", saved.ingredientGroups.single().ingredients.single().name)

        val copyId = repository.copyRecipeToBook(saved, other)
        val copy = assertNotNull(repository.observeRecipe(copyId).first())
        repository.deleteRecipe(id)
        assertNull(repository.observeRecipe(id).first())
        assertNull(AppFiles.read(photo))
        assertEquals(3L, AppFiles.size(copy.photos.single().uri))
        AppFiles.delete(copy.photos.single().uri)
    }

    @Test
    fun `the shopping list joins the same ingredient`() = runBlocking {
        repeat(2) { repository.shopping.addIngredientsToShoppingList(listOf(Ingredient("lentejas", 300.0, "g"))) }
        val item = repository.shopping.observeShoppingList().first().single().items.single()
        assertEquals(600.0, item.quantity)
    }

    @Test
    fun `a transaction that fails leaves nothing even with another inside`() = runBlocking {
        assertFailsWith<IllegalStateException> {
            db.withTransaction {
                db.withTransaction { repository.books.getOrCreateRecipeBookIdByName("Casa") }
                error("stop")
            }
        }
        assertEquals(emptyList(), repository.books.getAllRecipeBooksOnce())
    }
}
