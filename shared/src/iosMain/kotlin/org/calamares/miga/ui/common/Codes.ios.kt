package org.calamares.miga.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.calamares.miga.data.support.QrCode
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

@Composable
actual fun rememberCodeScanner(kind: CodeKind, prompt: String, onCode: (String) -> Unit): () -> Unit {
    val found by rememberUpdatedState(onCode)
    return remember(kind, prompt) { { openCodeScanner(kind, prompt) { found(it) } } }
}

actual fun qrImage(text: String, sizePx: Int): ImageBitmap? {
    val code = QrCode.of(text) ?: return null
    // Whole pixels for each module, so that the edges stay sharp; what is left over goes to the margin.
    val module = (sizePx / (code.size + 2 * MARGIN)).coerceAtLeast(1)
    val start = (sizePx - module * code.size) / 2
    val moduleAt = { pixel: Int -> (pixel - start).floorDiv(module) }
    val gray = ByteArray(sizePx * sizePx) { i ->
        val x = moduleAt(i % sizePx)
        val y = moduleAt(i / sizePx)
        if (x in 0 until code.size && y in 0 until code.size && code[x, y]) 0 else -1
    }
    return Image.makeRaster(ImageInfo(sizePx, sizePx, ColorType.GRAY_8, ColorAlphaType.OPAQUE), gray, sizePx).toComposeImageBitmap()
}

private const val MARGIN = 2
