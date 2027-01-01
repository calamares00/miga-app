package org.calamares.miga.ui.common

import androidx.compose.runtime.Composable

/** Dictation is not on iPhone yet (see SpeechDictation). */
@Composable
actual fun rememberMicrophone(onAnswer: (Boolean) -> Unit): () -> Unit = { onAnswer(false) }
