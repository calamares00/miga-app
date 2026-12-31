package org.calamares.miga.ui.components

import androidx.compose.ui.window.DialogProperties

actual fun wholeScreenDialog() = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
