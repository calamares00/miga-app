package org.calamares.miga.ui.components

import org.calamares.miga.appServices
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import org.calamares.miga.L10n
import org.calamares.miga.R

/**
 * Shows the latest deletion that can still be undone (see PendingDeletions) in [snackbarHostState],
 * with "Undo". Screens that list recipes or books call it, so a recipe deleted from its own
 * screen is offered back on the list the user returns to.
 */
@Composable
fun UndoDeletionSnackbar(snackbarHostState: SnackbarHostState) {
    val pending = appServices.repository.pendingDeletions
    LaunchedEffect(pending) {
        // A newer deletion replaces the snackbar of the previous one.
        pending.offer.filterNotNull().collectLatest { current ->
            pending.offered(current)
            val result = snackbarHostState.showSnackbar(
                message = current.message,
                actionLabel = L10n.str(R.string.undo),
                withDismissAction = true,
                duration = SnackbarDuration.Long
            )
            if (result == SnackbarResult.ActionPerformed) pending.undo(current)
        }
    }
}
