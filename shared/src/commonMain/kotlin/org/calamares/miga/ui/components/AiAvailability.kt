package org.calamares.miga.ui.components

import org.calamares.miga.appServices
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * `true` when the global AI switch (Settings > AI) is on. With it off, no AI option or text is
 * shown anywhere in the app.
 */
@Composable
fun rememberAiEnabled(): Boolean {
    val flow = remember { appServices.settingsRepository.observeAiEnabled() }
    val enabled by flow.collectAsStateWithLifecycle(initialValue = true)
    return enabled
}

/**
 * `true` when the cooking assistant can be used: the switch is on and at least one provider is
 * configured. Buttons and options that call the assistant are only shown then; with the switch on
 * but no provider they would only answer "set it up in Settings".
 */
@Composable
fun rememberAiReady(): Boolean {
    val flow = remember { appServices.settingsRepository.observeAiReady() }
    val ready by flow.collectAsStateWithLifecycle(initialValue = false)
    return ready
}
