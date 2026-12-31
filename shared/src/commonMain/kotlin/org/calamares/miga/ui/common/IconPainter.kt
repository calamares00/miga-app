package org.calamares.miga.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter
import org.calamares.miga.IconId

/** An icon of the shared code (R.drawable.x), ready to draw. */
@Composable
expect fun iconPainter(id: IconId): Painter
