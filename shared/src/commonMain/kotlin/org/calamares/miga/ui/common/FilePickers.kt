package org.calamares.miga.ui.common

import androidx.compose.runtime.Composable

/**
 * Lets the user keep a copy of a file of the app (its address, name and type) wherever they choose.
 * [onDone] says whether it was saved; nothing comes when they change their mind.
 */
@Composable
expect fun rememberFileSaver(onDone: (saved: Boolean) -> Unit): (uri: String, name: String, mimeType: String) -> Unit
