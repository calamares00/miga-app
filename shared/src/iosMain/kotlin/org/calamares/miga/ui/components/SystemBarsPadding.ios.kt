package org.calamares.miga.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable

@Composable
actual fun rememberSystemBarsPadding(): PaddingValues = WindowInsets.safeDrawing.asPaddingValues()
