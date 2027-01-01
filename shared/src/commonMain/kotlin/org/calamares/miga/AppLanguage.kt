package org.calamares.miga

import androidx.compose.runtime.Composable

/** UI language chosen in Settings. A null [tag] means "follow the system language". */
enum class AppLanguage(val tag: String?) {
    SYSTEM(null),
    SPANISH("es"),
    ENGLISH("en");

    companion object {
        fun fromTag(tag: String?): AppLanguage = entries.firstOrNull { it.tag == tag } ?: SYSTEM
    }
}

/** The choice of language inside the app, where the system lets it have one. */
interface LanguageChoice {
    val current: AppLanguage

    /** Changes it, which starts the app again. */
    @Composable
    fun rememberChange(): (AppLanguage) -> Unit
}
