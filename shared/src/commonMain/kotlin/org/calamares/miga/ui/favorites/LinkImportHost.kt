package org.calamares.miga.ui.favorites

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.data.ai.AiJobState
import org.calamares.miga.data.search.UrlImportOutcome

/**
 * Over every screen, at the bottom: the progress of a link imported from Favourites
 * ([LinkImports]) with a button to stop it, then either the editor with what was found
 * ([onFound]) or the reason there is nothing, as a message, without leaving the screen.
 */
@Composable
fun LinkImportHost(bottomPadding: Dp, onFound: (bookId: Long, url: String, importId: String) -> Unit, modifier: Modifier = Modifier) {
    val state by remember { LinkImports.observe() }.collectAsStateWithLifecycle(initialValue = null)
    val request by LinkImports.request.collectAsStateWithLifecycle()
    val progress by LinkImports.progress.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LifecycleResumeEffect(Unit) {
        LinkImports.watch(true)
        onPauseOrDispose { LinkImports.watch(false) }
    }

    LaunchedEffect(state) {
        val finished = state as? AiJobState.Finished ?: return@LaunchedEffect
        val current = request
        LinkImports.finish()
        when (val outcome = finished.result) {
            is UrlImportOutcome.Error -> snackbar.showSnackbar(outcome.reason, withDismissAction = true, duration = SnackbarDuration.Long)
            else -> if (current != null) onFound(current.bookId, current.url, LinkImports.handOff(outcome))
        }
    }

    Box(modifier = modifier.fillMaxWidth().padding(bottom = bottomPadding), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(
            visible = state is AiJobState.Running,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut()
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                tonalElevation = 6.dp,
                shadowElevation = 6.dp,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp).widthIn(max = 560.dp).fillMaxWidth()
            ) {
                Row(modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 3.dp)
                    Column(
                        modifier = Modifier.weight(1f).padding(horizontal = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }
                    ) {
                        Text(L10n.str(R.string.link_import_running), style = MaterialTheme.typography.titleSmall)
                        (progress?.detail ?: progress?.step)?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    TextButton(onClick = LinkImports::cancel) { Text(L10n.str(R.string.cancel)) }
                }
            }
        }
        SnackbarHost(snackbar)
    }
}
