package org.calamares.miga.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import org.calamares.miga.IconId
import org.calamares.miga.R
import org.calamares.miga.appFile
import org.jetbrains.compose.resources.decodeToImageVector

/** An icon of the shared code, drawn from the vector drawable in the app bundle. */
@Composable
fun iconPainter(id: IconId): Painter {
    val density = LocalDensity.current
    val image = remember(id, density) { appFile("drawable/${R.drawable.names[id.index]}.xml").orEmpty().encodeToByteArray().decodeToImageVector(density) }
    return rememberVectorPainter(image)
}
