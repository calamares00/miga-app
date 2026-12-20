package org.calamares.miga.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import org.calamares.miga.data.local.entity.OnlineRecipeEntity
import org.calamares.miga.data.local.entity.OnlineRecipeMarkEntity

/** Online recipes kept on this phone and the user's marks on them (see OnlineBooksRepository). */
@Dao
interface OnlineRecipeDao {

    @Query("SELECT * FROM online_recipes WHERE uid = :uid")
    suspend fun getCached(uid: String): OnlineRecipeEntity?

    @Query("SELECT * FROM online_recipes WHERE uid = :uid")
    fun observeCached(uid: String): Flow<OnlineRecipeEntity?>

    @Query("SELECT * FROM online_recipes")
    suspend fun getAllCached(): List<OnlineRecipeEntity>

    @Query("SELECT uid FROM online_recipes WHERE bookUid = :bookUid")
    fun observeCachedUids(bookUid: String): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putCached(entity: OnlineRecipeEntity)

    @Query("UPDATE online_recipes SET openedAt = :at WHERE uid = :uid")
    suspend fun touch(uid: String, at: Long)

    @Query("UPDATE online_recipes SET pinned = :pinned WHERE uid = :uid")
    suspend fun setPinned(uid: String, pinned: Boolean)

    @Query("DELETE FROM online_recipes WHERE uid IN (:uids)")
    suspend fun deleteCached(uids: Collection<String>)

    @Query("SELECT * FROM online_recipe_marks WHERE uid = :uid")
    suspend fun getMark(uid: String): OnlineRecipeMarkEntity?

    @Query("SELECT * FROM online_recipe_marks WHERE uid = :uid")
    fun observeMark(uid: String): Flow<OnlineRecipeMarkEntity?>

    @Query("SELECT * FROM online_recipe_marks WHERE bookUid = :bookUid")
    fun observeMarks(bookUid: String): Flow<List<OnlineRecipeMarkEntity>>

    @Query("SELECT * FROM online_recipe_marks")
    fun observeAllMarks(): Flow<List<OnlineRecipeMarkEntity>>

    @Query("SELECT * FROM online_recipe_marks")
    suspend fun getAllMarks(): List<OnlineRecipeMarkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putMark(entity: OnlineRecipeMarkEntity)

    @Query("DELETE FROM online_recipe_marks WHERE uid = :uid")
    suspend fun deleteMark(uid: String)

    @Query("DELETE FROM online_recipe_marks WHERE bookUid IN (:bookUids)")
    suspend fun deleteMarksForBooks(bookUids: Collection<String>)
}
