package org.calamares.miga.ui.common

import androidx.compose.runtime.Composable

/** Keeps the screen from turning off while this is shown and [on]. */
@Composable
expect fun KeepScreenOn(on: Boolean)
