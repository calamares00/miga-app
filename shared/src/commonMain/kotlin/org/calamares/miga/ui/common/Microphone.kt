package org.calamares.miga.ui.common

import androidx.compose.runtime.Composable

/**
 * A function that asks for the microphone when it is not allowed yet, and calls [onAnswer] with
 * whether it is. Already allowed, it answers at once.
 */
@Composable
expect fun rememberMicrophone(onAnswer: (Boolean) -> Unit): () -> Unit
