package org.calamares.miga.ui.common

import androidx.compose.runtime.Composable

/** Calls [onBack] when Android's back button or gesture is used. An iPhone has none: its screens carry their own button. */
@Composable
expect fun BackPress(enabled: Boolean = true, onBack: () -> Unit)
