package org.calamares.miga.data.backup

import org.calamares.miga.appServices
import kotlinx.coroutines.flow.first
import org.calamares.miga.data.export.RecipeExporter

/** Writes a full backup: the manual one (Settings > Backup) and the automatic one share it. */
object LibraryBackup {

    /**
     * Writes everything [contents] includes to [destination], encrypted with [password] when it is
     * given. The caller wipes the password afterwards.
     */
    suspend fun write(destination: String, contents: BackupContents, password: CharArray?) {
        val repository = appServices.repository
        val books = repository.books.getAllRecipeBooksOnce().filter { book ->
            !book.isOnline && (contents.serverBooks || book.syncConnectionId == null) && (contents.packs || book.packId == null)
        }
        val bookIds = books.map { it.id }.toSet()
        val recipes = repository.getAllRecipesOnce().filter { it.recipeBookId in bookIds }
        val templates = repository.shopping.observeShoppingTemplates().first()
        val stores = repository.shopping.observeShoppingStores().first()
        val settings = if (contents.settings) appServices.settingsRepository.exportForBackup() else null
        RecipeExporter.exportLibrary(destination, books, recipes, templates, stores, settings, password)
    }
}
