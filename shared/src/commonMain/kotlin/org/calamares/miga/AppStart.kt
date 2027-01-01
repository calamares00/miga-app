package org.calamares.miga

import org.calamares.miga.data.model.KitchenEquipment
import org.calamares.miga.data.model.RecipeCategories

/** What has to be ready in the database and the settings, looked at every time the app starts. */
suspend fun AppServices.prepareData() {
    settingsRepository.encryptStoredApiKeys()
    repository.sync.ensurePhotoUids()
    val appLanguage = if (L10n.language == "es") "es" else "en"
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
