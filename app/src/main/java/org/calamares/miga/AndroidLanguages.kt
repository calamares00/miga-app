package org.calamares.miga

import android.content.Context
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable

/** The language picker of the settings over [AppLocale]. */
class AndroidLanguages(private val context: Context) : LanguageChoice {
    override val current: AppLanguage get() = AppLocale.language(context)

    @Composable
    override fun rememberChange(): (AppLanguage) -> Unit {
        val activity = LocalActivity.current
        return { language -> activity?.let { AppLocale.setLanguage(it, language) } }
    }
}
