package org.calamares.miga.ui.components

import org.calamares.miga.appServices
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.calamares.miga.data.voice.DictationLanguages

/** Voice dictation language chosen in Settings, updated when the user changes it. */
@Composable
fun rememberDictationLanguage(): String {
    val settings = appServices.settingsRepository
    val tag by settings.observeDictationLanguage().collectAsStateWithLifecycle(initialValue = DictationLanguages.DEFAULT)
    return tag
}
