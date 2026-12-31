package org.calamares.miga.ui.common

import org.calamares.miga.data.local.AppAssets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import org.calamares.miga.IconId
import org.calamares.miga.R
import org.jetbrains.compose.resources.decodeToImageVector

@Composable
actual fun iconPainter(id: IconId): Painter {
    val density = LocalDensity.current
    val image = remember(id, density) { AppAssets.read("drawable/${R.drawable.names[id.index]}.xml").orEmpty().encodeToByteArray().decodeToImageVector(density) }
    return rememberVectorPainter(image)
}
