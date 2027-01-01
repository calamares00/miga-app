package org.calamares.miga.ui.common

import androidx.compose.runtime.Composable
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState

/** The swipe from the edge of the screen, which is the "back" of an iPhone. */
@Composable
actual fun BackPress(enabled: Boolean, onBack: () -> Unit) =
    NavigationBackHandler(rememberNavigationEventState(NavigationEventInfo.None), isBackEnabled = enabled, onBackCompleted = onBack)
