package org.calamares.miga.data.local

import android.app.Application
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Database migrations, run on the JVM with Robolectric against the schemas exported to
 * shared/schemas (one JSON per version, committed). Each test creates a database as an older version
 * left it, migrates it and lets Room check that the result is exactly the current schema, so a
 * migration that forgets a column or an index fails here instead of on the user's phone.
 *
 * Schemas are exported from version 20 on; older migrations are covered by the chain test.
 */
@RunWith(AndroidJUnit4::class)
// A plain Application: MigaApp's startup (sync scheduling with WorkManager, seeding) is not needed
// to open a database and fails under Robolectric.
@Config(sdk = [34], application = Application::class)
class MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test
    fun `migrations chain without gaps up to the current version`() {
        val steps = ALL_MIGRATIONS.map { it.startVersion to it.endVersion }
        steps.zipWithNext().forEach { (previous, next) -> assertEquals(previous.second, next.first) }
        steps.forEach { (from, to) -> assertEquals(from + 1, to) }
        assertEquals(AppDatabase.VERSION, steps.last().second)
    }

    @Test
    fun `20 to 21 keeps the recipes and adds the journal`() {
        helper.createDatabase(TEST_DB, 20).use { db ->
            db.execSQL(
                "INSERT INTO recipe_books (id, uid, name, coverPhotoUri, createdAt, updatedAt, isPinned) " +
                    "VALUES (1, 'book-1', 'Casa', NULL, 1, 1, 1)"
            )
            db.execSQL(
                "INSERT INTO recipes (id, uid, name, categoryId, recipeBookId, difficulty, prepTimeMinutes, cookTimeMinutes, " +
                    "servings, notes, source, isFavorite, timesCooked, createdAt, updatedAt) " +
                    "VALUES (7, 'recipe-7', 'Tortilla', NULL, 1, 'EASY', 10, 20, 4, NULL, NULL, 0, 3, 1, 1)"
            )
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 21, true, MIGRATION_20_21)

        db.query("SELECT name, timesCooked FROM recipes WHERE id = 7").use { cursor ->
            cursor.moveToFirst()
            assertEquals("Tortilla", cursor.getString(0))
            assertEquals(3, cursor.getInt(1))
        }
        db.query("SELECT isPinned FROM recipe_books WHERE id = 1").use { cursor ->
            cursor.moveToFirst()
            assertEquals(1, cursor.getInt(0))
        }
        db.execSQL("INSERT INTO recipe_journal (recipeId, text, createdAt) VALUES (7, 'Menos sal', 2)")
        db.query("SELECT COUNT(*) FROM recipe_journal WHERE recipeId = 7").use { cursor ->
            cursor.moveToFirst()
            assertEquals(1, cursor.getInt(0))
        }
    }

    @Test
    fun `21 to 22 keeps the ingredients and makes none optional`() {
        helper.createDatabase(TEST_DB, 21).use { db ->
            db.execSQL(
                "INSERT INTO recipe_books (id, uid, name, coverPhotoUri, createdAt, updatedAt, isPinned) " +
                    "VALUES (1, 'book-1', 'Casa', NULL, 1, 1, 0)"
            )
            db.execSQL(
                "INSERT INTO recipes (id, uid, name, categoryId, recipeBookId, difficulty, prepTimeMinutes, cookTimeMinutes, " +
                    "servings, notes, source, isFavorite, timesCooked, createdAt, updatedAt) " +
                    "VALUES (7, 'recipe-7', 'Tortilla', NULL, 1, 'EASY', 10, 20, 4, NULL, NULL, 0, 3, 1, 1)"
            )
            db.execSQL("INSERT INTO ingredients (recipeId, groupName, position, name, quantity, unit) VALUES (7, NULL, 0, 'huevo', 6, NULL)")
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 22, true, MIGRATION_21_22)

        db.query("SELECT name, optional FROM ingredients WHERE recipeId = 7").use { cursor ->
            cursor.moveToFirst()
            assertEquals("huevo", cursor.getString(0))
            assertEquals(0, cursor.getInt(1))
        }
    }

    @Test
    fun `22 to 23 keeps the books and leaves packs without a series`() {
        helper.createDatabase(TEST_DB, 22).use { db ->
            db.execSQL(
                "INSERT INTO recipe_books (id, uid, name, coverPhotoUri, createdAt, packId, packVersion, updatedAt, isPinned) " +
                    "VALUES (1, 'book-1', 'Cocina del mundo: México', NULL, 1, 'cocina-mexicana', 2, 1, 1)"
            )
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 23, true, MIGRATION_22_23)

        db.query("SELECT packId, packVersion, isPinned, packSeries FROM recipe_books WHERE id = 1").use { cursor ->
            cursor.moveToFirst()
            assertEquals("cocina-mexicana", cursor.getString(0))
            assertEquals(2, cursor.getInt(1))
            assertEquals(1, cursor.getInt(2))
            assertEquals(true, cursor.isNull(3))
        }
    }

    @Test
    fun `29 to 30 keeps the books as downloaded and adds the online recipes`() {
        helper.createDatabase(TEST_DB, 29).use { db ->
            db.execSQL(
                "INSERT INTO recipe_books (id, uid, name, coverPhotoUri, createdAt, updatedAt, isPinned, description, author) " +
                    "VALUES (1, 'book-1', 'Casa', NULL, 1, 1, 0, '', '')"
            )
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 30, true, MIGRATION_29_30)

        db.query("SELECT name, isOnline, onlineRecipeCount FROM recipe_books WHERE id = 1").use { cursor ->
            cursor.moveToFirst()
            assertEquals("Casa", cursor.getString(0))
            assertEquals(0, cursor.getInt(1))
            assertEquals(0, cursor.getInt(2))
        }
        db.execSQL("INSERT INTO online_recipes (uid, connectionId, bookUid, json, photosJson, openedAt) VALUES ('r1', 1, 'book-1', '{}', '[]', 5)")
        db.execSQL("INSERT INTO online_recipe_marks (uid, bookUid, summaryJson, updatedAt) VALUES ('r1', 'book-1', '{}', 5)")
        db.query("SELECT pinned FROM online_recipes WHERE uid = 'r1'").use { cursor ->
            cursor.moveToFirst()
            assertEquals(0, cursor.getInt(0))
        }
        db.query("SELECT isFavorite, rating FROM online_recipe_marks WHERE uid = 'r1'").use { cursor ->
            cursor.moveToFirst()
            assertEquals(0, cursor.getInt(0))
            assertEquals(true, cursor.isNull(1))
        }
    }

    @Test
    fun `30 to 31 keeps every book editable until the server says otherwise`() {
        helper.createDatabase(TEST_DB, 30).use { db ->
            db.execSQL(
                "INSERT INTO recipe_books (id, uid, name, coverPhotoUri, createdAt, updatedAt, isPinned, description, author, isOnline, onlineRecipeCount) " +
                    "VALUES (1, 'book-1', 'Casa', NULL, 1, 1, 0, '', '', 1, 12)"
            )
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 31, true, MIGRATION_30_31)

        db.query("SELECT name, isOnline, onlineRecipeCount, readOnly FROM recipe_books WHERE id = 1").use { cursor ->
            cursor.moveToFirst()
            assertEquals("Casa", cursor.getString(0))
            assertEquals(1, cursor.getInt(1))
            assertEquals(12, cursor.getInt(2))
            assertEquals(0, cursor.getInt(3))
        }
    }

    @Test
    fun `31 to 32 adds the dates and downloads everything again once`() {
        helper.createDatabase(TEST_DB, 31).use { db ->
            db.execSQL(
                "INSERT INTO recipe_books (id, uid, name, coverPhotoUri, createdAt, updatedAt, isPinned, description, author, isOnline, onlineRecipeCount, readOnly) " +
                    "VALUES (1, 'book-1', 'Casa', NULL, 1, 1, 0, '', '', 0, 0, 0)"
            )
            db.execSQL(
                "INSERT INTO recipes (id, uid, name, recipeBookId, difficulty, servings, isFavorite, timesCooked, createdAt, updatedAt) " +
                    "VALUES (1, 'flan', 'Flan', 1, 'EASY', 4, 0, 0, 100, 200)"
            )
            db.execSQL(
                "INSERT INTO sync_connections (id, label, serverUrl, namespaceId, accessToken, lastSyncedRevision, syncShopping, shoppingPulled, createdAt) " +
                    "VALUES (1, 'Casa', 'http://localhost', 'casa', 'x', 57, 0, 0, 1)"
            )
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 32, true, MIGRATION_31_32)

        db.query("SELECT createdAt, updatedAt, editedAt, publishedAt FROM recipes WHERE id = 1").use { cursor ->
            cursor.moveToFirst()
            assertEquals(100, cursor.getInt(0))
            assertEquals(200, cursor.getInt(1))
            assertEquals(true, cursor.isNull(2))
            assertEquals(true, cursor.isNull(3))
        }
        db.query("SELECT lastSyncedRevision FROM sync_connections WHERE id = 1").use { cursor ->
            cursor.moveToFirst()
            assertEquals(0, cursor.getInt(0))
        }
    }

    private companion object {
        const val TEST_DB = "migration-test.db"
    }
}
