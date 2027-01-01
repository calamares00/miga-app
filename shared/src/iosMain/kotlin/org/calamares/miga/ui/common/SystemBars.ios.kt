package org.calamares.miga.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect

/** Whether a screen wants the status bar in white. The app's view controller obeys (see MigaViewController). */
object StatusBar {
    var light = false
        private set
    var onChange: () -> Unit = {}

    internal fun set(light: Boolean) {
        this.light = light
        onChange()
    }
}

@Composable
actual fun LightSystemBars() {
    DisposableEffect(Unit) {
        StatusBar.set(true)
        onDispose { StatusBar.set(false) }
    }
}
