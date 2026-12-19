package org.calamares.miga.data.backup

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.first
import org.calamares.miga.MigaApp
import org.calamares.miga.data.export.RecipeExporter

/** Writes a full backup: the manual one (Settings > Backup) and the automatic one share it. */
object LibraryBackup {

    /**
     * Writes everything [contents] includes to [destination], encrypted with [password] when it is
     * given. The caller wipes the password afterwards.
     */
    suspend fun write(context: Context, destination: Uri, contents: BackupContents, password: CharArray?) {
        val app = context.applicationContext as MigaApp
        val repository = app.repository
        val books = repository.books.getAllRecipeBooksOnce().filter { book ->
            !book.isOnline && (contents.serverBooks || book.syncConnectionId == null) && (contents.packs || book.packId == null)
        }
        val bookIds = books.map { it.id }.toSet()
        val recipes = repository.getAllRecipesOnce().filter { it.recipeBookId in bookIds }
        val templates = repository.shopping.observeShoppingTemplates().first()
        val stores = repository.shopping.observeShoppingStores().first()
        val settings = if (contents.settings) app.settingsRepository.exportForBackup() else null
        RecipeExporter.exportLibrary(context, destination, books, recipes, templates, stores, settings, password)
    }
}
