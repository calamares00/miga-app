package org.calamares.miga.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap

/** What the camera looks for. */
enum class CodeKind { QR, PRODUCT_BARCODE }

/** A function that opens the camera to read a code, with [prompt] on screen, and gives its content to [onCode]. */
@Composable
expect fun rememberCodeScanner(kind: CodeKind, prompt: String, onCode: (String) -> Unit): () -> Unit

/**
 * Draws [text] as a QR code (black on white so any reader detects it); null when it does not fit in
 * a QR code.
 */
expect fun qrImage(text: String, sizePx: Int): ImageBitmap?
