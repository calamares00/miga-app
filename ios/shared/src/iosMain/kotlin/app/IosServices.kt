package org.calamares.miga

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okio.Path.Companion.toPath
import org.calamares.miga.data.export.IosRecipePrinter
import org.calamares.miga.data.export.RecipePrinter
import org.calamares.miga.data.local.AppDatabase
import org.calamares.miga.data.local.SettingsRepository
import org.calamares.miga.data.repository.RecipeRepository
import org.calamares.miga.data.repository.ShoppingContext
import org.calamares.miga.data.support.AppDispatchers
import org.calamares.miga.data.sync.SyncEngine
import org.calamares.miga.data.update.AppStore
import org.calamares.miga.data.update.CrashReports
import org.calamares.miga.data.backup.AutoBackupPlatform
import org.calamares.miga.data.backup.IosAutoBackup
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask

/** The iPhone's side of the app: MigaApp in Android. */
internal object IosServices : AppServices {
    private val scope = CoroutineScope(SupervisorJob() + AppDispatchers.io)
    private val documents = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true).first().toString()

    private val database: AppDatabase by lazy {
        Room.databaseBuilder<AppDatabase>("$documents/${AppDatabase.DATABASE_NAME}")
            // Not the phone's SQLite: Apple builds it without extensions and androidx.sqlite can't open it.
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(AppDispatchers.io)
            .build()
    }

    override val settingsRepository: SettingsRepository by lazy {
        SettingsRepository(PreferenceDataStoreFactory.createWithPath { "$documents/settings.preferences_pb".toPath() })
    }

    override val repository: RecipeRepository by lazy {
        RecipeRepository(
            database,
            ShoppingContext(settingsRepository.observeShoppingListUid(), settingsRepository.observeShoppingAuthor())
        ) { connectionId -> scope.launch { syncEngine.syncConnection(connectionId) } }
    }

    private val syncEngine: SyncEngine by lazy { SyncEngine(repository) }

    override val printer: RecipePrinter = IosRecipePrinter
    override val store: AppStore = object : AppStore {}
    override val crashReports: CrashReports? = null
    override val languages: LanguageChoice? = null
    override val autoBackup: AutoBackupPlatform = IosAutoBackup

    fun start() {
        scope.launch { prepareData() }
    }

    fun backUpIfDue() {
        scope.launch { IosAutoBackup.runIfDue() }
    }
}
