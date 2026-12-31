package org.calamares.miga.ui.components

import androidx.compose.ui.window.DialogProperties

/** A dialog as large as the screen, bars included: rememberSystemBarsPadding tells what to leave free. */
expect fun wholeScreenDialog(): DialogProperties
