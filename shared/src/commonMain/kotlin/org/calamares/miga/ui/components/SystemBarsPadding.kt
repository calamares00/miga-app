package org.calamares.miga.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable

/** Padding that keeps content clear of the system bars in a window of its own (Dialog). */
@Composable
expect fun rememberSystemBarsPadding(): PaddingValues
