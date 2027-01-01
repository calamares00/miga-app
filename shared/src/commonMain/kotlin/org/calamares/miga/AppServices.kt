package org.calamares.miga

import org.calamares.miga.data.backup.AutoBackupPlatform
import org.calamares.miga.data.export.RecipePrinter
import org.calamares.miga.data.local.SettingsRepository
import org.calamares.miga.data.update.AppStore
import org.calamares.miga.data.update.CrashReports
import org.calamares.miga.data.repository.RecipeRepository

/** What lives as long as the app: its recipes and its settings. */
interface AppServices {
    val repository: RecipeRepository
    val settingsRepository: SettingsRepository

    /** Null while the system has no way to draw recipes: those options are not offered then. */
    val printer: RecipePrinter?

    val store: AppStore

    /** Null where the system keeps them itself. */
    val crashReports: CrashReports?

    /** Null where the language of each app is chosen in the phone's settings. */
    val languages: LanguageChoice?

    /** The automatic backup, under the manual one in the settings; null where there is none. */
    val autoBackup: AutoBackupPlatform?
}

/** Set by each system's app as it starts. */
lateinit var appServices: AppServices
