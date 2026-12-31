package org.calamares.miga.ui.common

import androidx.compose.runtime.Composable

/** A function that asks to be allowed to show notifications, when the phone has not been asked yet. */
@Composable
expect fun rememberNotificationPermission(): () -> Unit
