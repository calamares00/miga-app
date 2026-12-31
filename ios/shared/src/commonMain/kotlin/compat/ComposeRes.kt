package androidx.compose.ui.res

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import org.calamares.miga.R
import org.calamares.miga.appFile
import org.jetbrains.compose.resources.decodeToImageVector

/** The Android app's own vector drawables, read from the app bundle. */
@Composable
fun painterResource(id: Int): Painter {
    val density = LocalDensity.current
    val image = remember(id, density) { appFile("drawable/${R.drawable.names[id]}.xml").orEmpty().encodeToByteArray().decodeToImageVector(density) }
    return rememberVectorPainter(image)
}
