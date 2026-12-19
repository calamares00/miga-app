package org.calamares.miga.data.repository

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.calamares.miga.data.local.AppDatabase
import org.calamares.miga.data.local.entity.RecipeBookEntity
import org.calamares.miga.data.local.entity.RecipeEntity
import org.calamares.miga.data.local.entity.SyncConnectionEntity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Moving a recipe to another book must reach the server, or it keeps it in the old one. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class MoveRecipeSyncTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val notified = mutableListOf<Long>()
    private val repo = RecipeRepository(db, onSyncChangeEnqueued = { notified += it })

    @After
    fun tearDown() = db.close()

    private suspend fun connection(label: String) =
        db.syncConnectionDao().insert(SyncConnectionEntity(label = label, serverUrl = "http://x", namespaceId = label, accessToken = "t", createdAt = 0))

    private suspend fun book(uid: String, connectionId: Long?) =
        db.recipeBookDao().insert(RecipeBookEntity(uid = uid, name = uid, coverPhotoUri = null, createdAt = 0L, syncConnectionId = connectionId))

    private suspend fun recipeIn(bookId: Long) = db.recipeDao().insertRecipe(
        RecipeEntity(uid = "r1", name = "Halloween fingers", categoryId = null, recipeBookId = bookId, difficulty = "EASY",
            prepTimeMinutes = null, cookTimeMinutes = null, servings = 4, notes = "", source = "", isFavorite = false,
            timesCooked = 0, createdAt = 0, updatedAt = 1000)
    )

    private suspend fun pending(connectionId: Long) =
        db.pendingSyncChangeDao().getPendingForConnection(connectionId).map { "${it.entityType} ${it.changeType} ${it.uid}" }

    @Test
    fun `a move between books of the same server uploads the recipe with its new book`() = runBlocking {
        val casa = connection("casa")
        val recipeId = recipeIn(book("thermomix", casa))
        val target = book("postres", casa)

        repo.moveRecipeToBook(recipeId, target)

        val moved = db.recipeDao().getRecipeOnce(recipeId)!!
        assertEquals(target, moved.recipeBookId)
        assertTrue(moved.updatedAt > 1000)
        assertEquals(listOf("RECIPE UPSERT r1"), pending(casa))
        assertEquals(listOf(casa), notified.distinct())
    }

    @Test
    fun `a move to a local book removes it from the server`() = runBlocking {
        val casa = connection("casa")
        val recipeId = recipeIn(book("thermomix", casa))

        repo.moveRecipeToBook(recipeId, book("local", null))

        assertEquals(listOf("RECIPE DELETE r1"), pending(casa))
    }

    @Test
    fun `a move from a local book uploads it`() = runBlocking {
        val casa = connection("casa")
        val recipeId = recipeIn(book("local", null))

        repo.moveRecipeToBook(recipeId, book("postres", casa))

        assertEquals(listOf("RECIPE UPSERT r1"), pending(casa))
    }

    @Test
    fun `a move to another server leaves the old one and goes to the new one`() = runBlocking {
        val casa = connection("casa")
        val pueblo = connection("pueblo")
        val recipeId = recipeIn(book("thermomix", casa))

        repo.moveRecipeToBook(recipeId, book("abuela", pueblo))

        assertEquals(listOf("RECIPE DELETE r1"), pending(casa))
        assertEquals(listOf("RECIPE UPSERT r1"), pending(pueblo))
    }
}
