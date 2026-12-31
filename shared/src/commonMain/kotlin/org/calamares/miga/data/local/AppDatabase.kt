package org.calamares.miga.data.local

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import org.calamares.miga.data.local.dao.CategoryDao
import org.calamares.miga.data.local.dao.FollowDao
import org.calamares.miga.data.local.dao.ContentDao
import org.calamares.miga.data.local.dao.IngredientCatalogDao
import org.calamares.miga.data.local.dao.IngredientCategoryDao
import org.calamares.miga.data.local.dao.PendingSyncChangeDao
import org.calamares.miga.data.local.dao.OnlineRecipeDao
import org.calamares.miga.data.local.dao.RecipeBookDao
import org.calamares.miga.data.local.dao.RecipeDao
import org.calamares.miga.data.local.dao.ShoppingHistoryDao
import org.calamares.miga.data.local.dao.ShoppingListDao
import org.calamares.miga.data.local.dao.ShoppingListsDao
import org.calamares.miga.data.local.dao.ShoppingStoreDao
import org.calamares.miga.data.local.dao.ShoppingTemplateDao
import org.calamares.miga.data.local.dao.SyncConnectionDao
import org.calamares.miga.data.local.dao.TagDao
import org.calamares.miga.data.local.dao.UtensilDao
import org.calamares.miga.data.local.entity.CategoryEntity
import org.calamares.miga.data.local.entity.FollowedSourceEntity
import org.calamares.miga.data.local.entity.SavedPostEntity
import org.calamares.miga.data.local.entity.SourcePostEntity
import org.calamares.miga.data.local.entity.IngredientCatalogEntity
import org.calamares.miga.data.local.entity.IngredientCategoryEntity
import org.calamares.miga.data.local.entity.IngredientEntity
import org.calamares.miga.data.local.entity.PendingSyncChangeEntity
import org.calamares.miga.data.local.entity.OnlineRecipeEntity
import org.calamares.miga.data.local.entity.OnlineRecipeMarkEntity
import org.calamares.miga.data.local.entity.RecipeBookEntity
import org.calamares.miga.data.local.entity.RecipeEntity
import org.calamares.miga.data.local.entity.RecipePhotoEntity
import org.calamares.miga.data.local.entity.RecipeTagCrossRef
import org.calamares.miga.data.local.entity.RecipeUtensilCrossRef
import org.calamares.miga.data.local.entity.ShoppingHistoryEntity
import org.calamares.miga.data.local.entity.ShoppingListEntity
import org.calamares.miga.data.local.entity.ShoppingListItemEntity
import org.calamares.miga.data.local.entity.ShoppingStoreEntity
import org.calamares.miga.data.local.entity.ShoppingTemplateEntity
import org.calamares.miga.data.local.entity.StepEntity
import org.calamares.miga.data.local.entity.SyncConnectionEntity
import org.calamares.miga.data.local.entity.TagEntity
import org.calamares.miga.data.local.entity.UtensilEntity
import org.calamares.miga.data.local.entity.RecipeNoteEntity
import org.calamares.miga.data.local.dao.RecipeNoteDao

@ConstructedBy(AppDatabaseConstructor::class)
@Database(
    entities = [
        RecipeEntity::class,
        IngredientEntity::class,
        StepEntity::class,
        CategoryEntity::class,
        TagEntity::class,
        UtensilEntity::class,
        RecipePhotoEntity::class,
        RecipeTagCrossRef::class,
        RecipeUtensilCrossRef::class,
        RecipeBookEntity::class,
        IngredientCatalogEntity::class,
        IngredientCategoryEntity::class,
        ShoppingListItemEntity::class,
        ShoppingHistoryEntity::class,
        ShoppingTemplateEntity::class,
        ShoppingStoreEntity::class,
        ShoppingListEntity::class,
        SyncConnectionEntity::class,
        PendingSyncChangeEntity::class,
        RecipeNoteEntity::class,
        FollowedSourceEntity::class,
        SourcePostEntity::class,
        SavedPostEntity::class,
        OnlineRecipeEntity::class,
        OnlineRecipeMarkEntity::class
    ],
    // The schema of each version is exported to shared/schemas by Room's Gradle plugin (see
    // shared/build.gradle.kts) for the migration tests; a new version needs its JSON committed.
    version = AppDatabase.VERSION,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun recipeDao(): RecipeDao
    abstract fun categoryDao(): CategoryDao
    abstract fun tagDao(): TagDao
    abstract fun utensilDao(): UtensilDao
    abstract fun recipeBookDao(): RecipeBookDao
    abstract fun ingredientCatalogDao(): IngredientCatalogDao
    abstract fun ingredientCategoryDao(): IngredientCategoryDao
    abstract fun shoppingListDao(): ShoppingListDao
    abstract fun shoppingHistoryDao(): ShoppingHistoryDao
    abstract fun shoppingTemplateDao(): ShoppingTemplateDao
    abstract fun shoppingStoreDao(): ShoppingStoreDao
    abstract fun shoppingListsDao(): ShoppingListsDao
    abstract fun syncConnectionDao(): SyncConnectionDao
    abstract fun pendingSyncChangeDao(): PendingSyncChangeDao
    abstract fun contentDao(): ContentDao
    abstract fun recipeNoteDao(): RecipeNoteDao
    abstract fun followDao(): FollowDao
    abstract fun onlineRecipeDao(): OnlineRecipeDao

    companion object {
        const val DATABASE_NAME = "recetario.db"

        /** Current schema version; a new one needs a migration in ALL_MIGRATIONS and its schema committed. */
        const val VERSION = 32
    }
}

/** How Room creates the database where there is no reflection (iPhone). It writes the other half. */
@Suppress("KotlinNoActualForExpect")
expect object AppDatabaseConstructor : RoomDatabaseConstructor<AppDatabase> {
    override fun initialize(): AppDatabase
}
