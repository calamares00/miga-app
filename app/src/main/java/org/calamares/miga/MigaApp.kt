package org.calamares.miga

import org.calamares.miga.data.export.AndroidRecipePrinter
import org.calamares.miga.data.export.RecipePrinter
import org.calamares.miga.data.ai.AiWorkNotice
import androidx.datastore.preferences.preferencesDataStore
import org.calamares.miga.data.local.AppContext
import org.calamares.miga.android.BuildConfig
import org.calamares.miga.widget.ShoppingWidgets
import android.content.Context
import android.app.Application
import androidx.room.Room
import org.calamares.miga.crash.CrashReporter
import org.calamares.miga.data.local.ALL_MIGRATIONS
import org.calamares.miga.data.local.AppDatabase
import org.calamares.miga.data.local.SettingsRepository
import org.calamares.miga.data.model.KitchenEquipment
import org.calamares.miga.data.model.RecipeCategories
import org.calamares.miga.data.repository.RecipeRepository
import org.calamares.miga.data.repository.ShoppingContext
import org.calamares.miga.data.support.AppDispatchers
import org.calamares.miga.data.sync.SyncEngine
import org.calamares.miga.data.update.AndroidAppStore
import org.calamares.miga.data.update.AppStore
import org.calamares.miga.data.update.CrashReports
import org.calamares.miga.data.sync.SyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import org.calamares.miga.data.backup.AutoBackupWorker

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

open class MigaApp : Application(), AppServices {

    private val applicationScope = CoroutineScope(SupervisorJob() + AppDispatchers.io)

    val database: AppDatabase by lazy {
        Room.databaseBuilder(this, AppDatabase::class.java, AppDatabase.DATABASE_NAME)
            .addMigrations(*ALL_MIGRATIONS)
            // Only databases older than the first migration may be wiped; a missing migration for a
            // newer version fails loudly instead of silently deleting the user's recipes.
            .fallbackToDestructiveMigrationFrom(true, 1, 2, 3)
            .build()
    }

    /**
     * Every locally queued sync change triggers an immediate background upload, on top of the sync
     * on app start and the periodic SyncWorker, so changes reach other devices quickly.
     */
    override val repository: RecipeRepository by lazy {
        RecipeRepository(
            database,
            ShoppingContext(settingsRepository.observeShoppingListUid(), settingsRepository.observeShoppingAuthor())
        ) { connectionId -> triggerBackgroundSync(connectionId) }
    }
    override val settingsRepository: SettingsRepository by lazy { SettingsRepository(settingsDataStore) }
    override val printer: RecipePrinter by lazy { AndroidRecipePrinter(this) }
    override val store: AppStore by lazy { AndroidAppStore(this) }
    override val crashReports: CrashReports get() = CrashReporter

    private val syncEngine: SyncEngine by lazy { SyncEngine(repository) }

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        AppLocale.init(base)
        AppContext.app = this
        appServices = this
        AppInfo.version = BuildConfig.VERSION_NAME
        AppInfo.versionCode = BuildConfig.VERSION_CODE
        AppInfo.debug = BuildConfig.DEBUG
        AppInfo.fromPlayStore = BuildConfig.FLAVOR == "play"
    }

    override fun onCreate() {
        super.onCreate()
        AppLocale.init(this)
        // Installed first so that a crash during the rest of the startup is also captured.
        CrashReporter.install(this)
        AiWorkNotice.start(this)
        ShoppingWidgets.start(this, applicationScope)
        applicationScope.launch {
            settingsRepository.encryptStoredApiKeys()
            repository.sync.ensurePhotoUids()
            val appLanguage = if (AppLocale.locale().language == "es") "es" else "en"
            var seedLanguage = settingsRepository.seedLanguage(appLanguage)
            // The default catalogue follows the app language: created in one language, it is
            // translated when the user switches (only the names nobody has changed).
            if (seedLanguage != appLanguage && settingsRepository.areDefaultsSetUp()) {
                repository.relocalizeDefaults(from = seedLanguage, to = appLanguage)
                settingsRepository.setSeedLanguage(appLanguage)
                seedLanguage = appLanguage
            }
            // Only once: what the user deletes or renames afterwards stays that way.
            if (!settingsRepository.areDefaultsSetUp()) {
                repository.normalizeUtensils(seedLanguage)
                repository.seedDefaultUtensils(seedLanguage)
                repository.seedDefaultCategories(seedLanguage)
                repository.seedIngredientCatalogDefaults(seedLanguage)
                settingsRepository.setDefaultsSetUp()
            }
            // Categories added later (Repostería, Helados y sorbetes...), once: Clean up offers to
            // move the user's similar ones into them.
            if (!settingsRepository.areNewCategoriesSetUp()) {
                repository.seedCategories(RecipeCategories.ADDED_LATER.map { it.name(seedLanguage) })
                settingsRepository.setNewCategoriesSetUp()
            }
            // Kitchen equipment added later (Gofrera, Soplete...), once.
            if (!settingsRepository.isNewEquipmentSetUp()) {
                KitchenEquipment.addedLater(seedLanguage).forEach { repository.addUtensil(it) }
                settingsRepository.setNewEquipmentSetUp()
            }
        }
        schedulePeriodicSync()
    }

    /**
     * Background work: the periodic sync, and the automatic backup kept scheduled after an update
     * or a restore (an unchanged schedule keeps its next run). Apart so the interface tests, which
     * have no WorkManager, can start the app without it.
     */
    protected open fun schedulePeriodicSync() {
        SyncWorker.enqueuePeriodic(this)
        applicationScope.launch { AutoBackupWorker.schedule(this@MigaApp, settingsRepository.observeAutoBackupConfig().first()) }
    }

    /**
     * Best effort: if it fails (offline, server down) the outbox is retried by the next manual,
     * on-start or periodic sync.
     */
    private fun triggerBackgroundSync(connectionId: Long) {
        applicationScope.launch { syncEngine.syncConnection(connectionId) }
    }
}
