package org.calamares.miga.data.sync

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.calamares.miga.MigaApp
import org.calamares.miga.data.export.IngredientDto
import org.calamares.miga.data.export.IngredientGroupDto
import org.calamares.miga.data.model.HealthColorLevel
import org.calamares.miga.data.model.Ingredient
import org.calamares.miga.data.model.IngredientGroup
import org.calamares.miga.data.model.RecipeBookDraft
import org.calamares.miga.data.model.StepGroup
import org.calamares.miga.data.model.emptyRecipeDraft
import org.calamares.miga.ui.list.TestMigaApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The assistant's health rating and nutrition travel with a recipe (schema 3, miga-server 1.7.0):
 * only while they describe its ingredients and steps, and the newer one wins.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = TestMigaApp::class)
class SyncAnalysesTest {

    private val app: MigaApp = ApplicationProvider.getApplicationContext()
    private val repository = app.repository
    private val ingredients = listOf(IngredientGroup(null, listOf(Ingredient("huevos", 3.0, null), Ingredient("patatas", 500.0, "g"))))
    private val steps = listOf(StepGroup(null, listOf("Fríe las patatas.", "Cuaja la tortilla.")))

    private fun recipe(): Long = runBlocking {
        val bookId = repository.books.saveRecipeBook(RecipeBookDraft(name = "Casa", coverPhotoUri = null))
        repository.saveRecipe(emptyRecipeDraft(bookId).copy(name = "Tortilla", ingredientGroups = ingredients, stepGroups = steps, servings = 4))
    }

    private val fingerprint get() = repository.computeHealthFingerprint(ingredients, steps)

    @Test
    fun `an analysis is sent only while it matches the recipe`() = runBlocking {
        val id = recipe()
        assertNull(repository.sync.getRecipeSyncDto(id)!!.health)
        repository.saveHealthRating(id, HealthColorLevel.GREEN, "Equilibrada", fingerprint, 1000)
        repository.saveNutritionInfo(id, 300, 12.0, 30.0, 14.0, "of other ingredients", 1000)
        val dto = repository.sync.getRecipeSyncDto(id)!!
        assertEquals(RECIPE_SYNC_SCHEMA, dto.schema)
        assertEquals(HealthSyncDto("GREEN", "Equilibrada", 1000), dto.health)
        assertNull(dto.nutrition)
    }

    @Test
    fun `the server's analyses are taken unless this phone has a newer one`() = runBlocking {
        val id = recipe()
        val sent = repository.sync.getRecipeSyncDto(id)!!
        val remote = sent.copy(
            health = HealthSyncDto("red", "Mucha fritura", 5000),
            nutrition = NutritionSyncDto(420, 15.0, 35.0, 25.0, 5000),
            updatedAt = sent.updatedAt + 1
        )
        repository.sync.applyRemoteRecipeUpsert(remote)
        val pulled = repository.sync.getRecipeSyncDto(id)!!
        assertEquals(HealthSyncDto("RED", "Mucha fritura", 5000), pulled.health)
        assertEquals(420, pulled.nutrition!!.caloriesPerServing)

        repository.saveHealthRating(id, HealthColorLevel.YELLOW, "Mía, más nueva", fingerprint, 9000)
        repository.sync.applyRemoteRecipeUpsert(remote.copy(updatedAt = remote.updatedAt + 1))
        assertEquals("Mía, más nueva", repository.sync.getRecipeSyncDto(id)!!.health!!.description)

        // Without analyses (an older server) and other ingredients: none is kept.
        repository.sync.applyRemoteRecipeUpsert(
            remote.copy(health = null, nutrition = null, schema = 2, updatedAt = remote.updatedAt + 2,
                ingredientGroups = listOf(IngredientGroupDto(null, listOf(IngredientDto("huevos", 6.0, null)))))
        )
        val changed = repository.sync.getRecipeSyncDto(id)!!
        assertNull(changed.health)
        assertNull(changed.nutrition)
    }
}
