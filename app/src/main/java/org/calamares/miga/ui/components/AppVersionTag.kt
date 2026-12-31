package org.calamares.miga.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.calamares.miga.L10n
import org.calamares.miga.MigaApp
import org.calamares.miga.R
import org.calamares.miga.android.BuildConfig
import org.calamares.miga.data.remote.AppUpdateClient
import org.calamares.miga.data.update.AppChannel

/**
 * The app's version, small, with a "Beta" mark when it is newer than the latest stable release
 * (see AppChannel). The latest stable version is the one the update check already asks GitHub
 * for; it is kept, so the mark is right offline too, and refreshed here in the background.
 */
@Composable
fun AppVersionTag(modifier: Modifier = Modifier) {
    val settings = (LocalContext.current.applicationContext as MigaApp).settingsRepository
    val latestStable by remember { settings.observeLatestStableVersion() }.collectAsStateWithLifecycle(initialValue = null)
    LaunchedEffect(Unit) {
        AppUpdateClient.fetchLatest()?.let { settings.setLatestStableVersion(it.versionName) }
    }
    val label = AppChannel.label(BuildConfig.VERSION_NAME, latestStable)
    val description = if (label.beta) L10n.str(R.string.app_version_beta_x, label.version) else L10n.str(R.string.app_version_x, label.version)
    Row(
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("v${label.version}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (label.beta) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer,
                modifier = Modifier.padding(start = 6.dp)
            ) {
                Text(
                    L10n.str(R.string.app_version_beta),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                )
            }
        }
    }
}
