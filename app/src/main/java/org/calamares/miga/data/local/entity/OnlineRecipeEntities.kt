package org.calamares.miga.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A recipe of an online book opened on this phone (see OnlineBooksRepository): the server's copy
 * as JSON (an OnlineRecipeDto) and its photos stored on this phone, so it opens again without a
 * connection. The most recently opened ones are kept; [pinned] ones ("Download to use offline")
 * are never evicted.
 */
@Entity(tableName = "online_recipes", indices = [Index("bookUid")])
data class OnlineRecipeEntity(
    @PrimaryKey val uid: String,
    val connectionId: Long,
    val bookUid: String,
    /** OnlineRecipeDto as JSON. */
    val json: String,
    /** The photos stored on this phone as JSON (a list of OnlineCachedPhoto). */
    val photosJson: String,
    val openedAt: Long,
    @ColumnInfo(defaultValue = "0") val pinned: Boolean = false
)

/**
 * The user's own marks on a recipe of an online book, by recipe uid: personal, like the favourite
 * and rating of a downloaded recipe, and never sent to the server. [summaryJson] (an
 * OnlineRecipeSummaryDto) lets the favourites be listed without a connection.
 */
@Entity(tableName = "online_recipe_marks", indices = [Index("bookUid")])
data class OnlineRecipeMarkEntity(
    @PrimaryKey val uid: String,
    val bookUid: String,
    @ColumnInfo(defaultValue = "0") val isFavorite: Boolean = false,
    val rating: Int? = null,
    val summaryJson: String,
    val updatedAt: Long
)
