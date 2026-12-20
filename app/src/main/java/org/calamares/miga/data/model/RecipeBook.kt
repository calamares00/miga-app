package org.calamares.miga.data.model

data class RecipeBook(
    val id: Long = 0L,
    val uid: String,
    val name: String,
    val coverPhotoUri: String?,
    /** Id of the installed pack (see PacksCatalogClient); null for a user's own editable book. */
    val packId: String? = null,
    val packVersion: Int? = null,
    /** Sync connection the book belongs to (see SyncConnection); null for a local book. */
    val syncConnectionId: Long? = null,
    /** Shown first in the books list (see RecipeBookSummary.isPinned). */
    val isPinned: Boolean = false,
    /** Series of an installed pack, from the catalogue (see RecipeBookEntity.packSeries). */
    val packSeries: String? = null,
    /** Who shared the book with the user, and when (see RecipeBookEntity.sharedBy). */
    val sharedBy: String? = null,
    val sharedAt: Long? = null,
    /** Description, author and the look of a cover without a photo (see RecipeBookEntity.description). */
    val description: String = "",
    val author: String = "",
    val coverColor: String? = null,
    val coverEmoji: String? = null,
    /** Browsed on the server instead of downloaded (see RecipeBookEntity.isOnline). */
    val isOnline: Boolean = false,
    /** Locked by the server's admin (see RecipeBookEntity.readOnly). */
    val readOnly: Boolean = false
) {
    /** Recipes can be saved, moved or copied into it: not locked nor an online book. */
    val acceptsRecipes: Boolean get() = !isLocked && !isOnline

    /** Cannot be changed from this phone: a pack, or a server book locked by its admin. */
    val isLocked: Boolean get() = isPack || readOnly

    /**
     * Pack books are read-only: they cannot be renamed, get a new cover or have recipes added or
     * removed.
     */
    val isPack: Boolean get() = packId != null

    /**
     * Synced books are editable, unlike packs, unless the server's admin locked them
     * ([readOnly]); they differ by a badge and by what the sync engine does with them.
     */
    val isSynced: Boolean get() = syncConnectionId != null
}

data class RecipeBookSummary(
    val id: Long,
    val name: String,
    val coverPhotoUri: String?,
    val recipeCount: Int,
    val packId: String? = null,
    val packVersion: Int? = null,
    val syncConnectionId: Long? = null,
    /** Shown first in the books list, with a pin on its cover. */
    val isPinned: Boolean = false,
    val packSeries: String? = null,
    /** Who shared the book with the user (see RecipeBookEntity.sharedBy), shown under its name. */
    val sharedBy: String? = null,
    /** Shown on the cover (see RecipeBookEntity.author, coverColor and coverEmoji). */
    val author: String = "",
    val coverColor: String? = null,
    val coverEmoji: String? = null,
    /** Browsed on the server (see RecipeBookEntity.isOnline); [recipeCount] is then the server's. */
    val isOnline: Boolean = false,
    /** Locked by the server's admin (see RecipeBookEntity.readOnly), shown with a lock. */
    val readOnly: Boolean = false
) {
    val isPack: Boolean get() = packId != null
    val isSynced: Boolean get() = syncConnectionId != null

    /** Cannot be changed from this phone: a pack, or a server book locked by its admin. */
    val isLocked: Boolean get() = isPack || readOnly

    /** Recipes can be saved, moved or copied into it: not locked nor an online book. */
    val acceptsRecipes: Boolean get() = !isLocked && !isOnline

    /**
     * Can be sent as a file or link: not a pack (whoever receives it installs it from the
     * catalogue) nor an online book (its recipes are not here). A locked server book can.
     */
    val canBeShared: Boolean get() = !isPack && !isOnline
}

data class RecipeBookDraft(
    val id: Long = 0L,
    /** Only set on import, to keep the uid of the exported book; null generates a new one. */
    val uid: String? = null,
    val name: String,
    val coverPhotoUri: String?,
    val description: String = "",
    val author: String = "",
    val coverColor: String? = null,
    val coverEmoji: String? = null
)

fun RecipeBook.toDraft() = RecipeBookDraft(
    id = id, uid = uid, name = name, coverPhotoUri = coverPhotoUri,
    description = description, author = author, coverColor = coverColor, coverEmoji = coverEmoji
)

/**
 * What a user writes about a book besides its name: description, author and the look of a cover
 * without a photo. Imported values are trimmed to sensible lengths.
 */
data class BookDetails(
    val description: String = "",
    val author: String = "",
    val coverColor: String? = null,
    val coverEmoji: String? = null
) {
    fun cleaned() = BookDetails(
        description = description.trim().take(MAX_DESCRIPTION),
        author = author.trim().take(MAX_AUTHOR),
        coverColor = coverColor?.takeIf { BookColor.fromName(it) != null },
        coverEmoji = coverEmoji?.trim()?.take(MAX_EMOJI)?.ifEmpty { null }
    )

    /**
     * These details updated with what a synced copy sends: null means "not sent" (an older app or
     * server) and keeps the current value; an empty text clears it.
     */
    fun updatedWith(description: String?, author: String?, coverColor: String?, coverEmoji: String?) = BookDetails(
        description = description ?: this.description,
        author = author ?: this.author,
        coverColor = if (coverColor == null) this.coverColor else coverColor.ifEmpty { null },
        coverEmoji = if (coverEmoji == null) this.coverEmoji else coverEmoji.ifEmpty { null }
    ).cleaned()

    companion object {
        const val MAX_DESCRIPTION = 300
        const val MAX_AUTHOR = 60
        private const val MAX_EMOJI = 16
    }
}

val RecipeBook.details: BookDetails get() = BookDetails(description, author, coverColor, coverEmoji)

fun emptyRecipeBookDraft() = RecipeBookDraft(id = 0L, name = "", coverPhotoUri = null)
