package dev.paperreader.app.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import dev.paperreader.app.R
import dev.paperreader.app.extensions.ExtensionInstallState
import dev.paperreader.app.ui.components.ExtensionReleaseRow
import dev.paperreader.app.ui.components.PaperSurface
import dev.paperreader.app.ui.components.StatusBadge
import dev.paperreader.app.ui.theme.PaperIcon
import dev.paperreader.app.ui.theme.PaperIconKey
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.logic.plugin.ExtensionStoreRecord
import dev.paperreader.logic.plugin.VerifiedExtensionRelease

@Composable
internal fun ExtensionStoreCard(
    store: ExtensionStoreRecord,
    refreshing: Boolean,
    enabled: Boolean,
    onRefresh: () -> Unit,
    onRemove: () -> Unit,
    installStates: Map<String, ExtensionInstallState>,
    blockedPackages: Set<String>,
    installedVersions: Map<String, Long>,
    onInstallExtension: (VerifiedExtensionRelease) -> Unit,
    onDismissInstallState: (String) -> Unit,
    initiallyExpanded: Boolean = false,
) {
    var releasesExpanded by rememberSaveable(store.index.storeId) { mutableStateOf(initiallyExpanded) }
    val releaseCount = store.index.releases.size
    val releaseCountLabel = pluralStringResource(
        R.plurals.extension_release_count,
        releaseCount,
        releaseCount,
    )
    val releaseToggleDescription = stringResource(
        if (releasesExpanded) R.string.hide_store_releases_accessibility
        else R.string.show_store_releases_accessibility,
        store.index.displayName,
    )
    val refreshingStoreDescription = stringResource(R.string.refreshing_store)
    PaperSurface(contentPadding = PaddingValues(12.dp)) {
        Text(
            store.index.displayName,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (releaseCount > 0) {
                TextButton(
                    onClick = { releasesExpanded = !releasesExpanded },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = releaseToggleDescription },
                    colors = ButtonDefaults.textButtonColors(contentColor = PaperTheme.tokens.inkMuted),
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Text(releaseCountLabel, style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onRefresh, enabled = enabled && !refreshing) {
                if (refreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .size(22.dp)
                            .semantics {
                                contentDescription = refreshingStoreDescription
                            },
                        color = PaperTheme.tokens.ink,
                        strokeWidth = 2.dp,
                    )
                } else {
                    PaperIcon(PaperIconKey.SYNC, contentDescription = stringResource(R.string.refresh_store))
                }
            }
            if (store.pinned) {
                StatusBadge(
                    text = stringResource(R.string.store_pinned),
                    color = PaperTheme.tokens.success,
                )
            } else {
                IconButton(onClick = onRemove, enabled = enabled) {
                    PaperIcon(PaperIconKey.DELETE, contentDescription = stringResource(R.string.remove_store))
                }
            }
        }
        if (releasesExpanded && store.index.releases.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            store.index.releases.forEach { release ->
                ExtensionReleaseRow(
                    release = release,
                    installState = installStates[release.packageName],
                    blocked = release.packageName in blockedPackages,
                    installedVersionCode = installedVersions[release.packageName],
                    onInstallExtension = onInstallExtension,
                    onDismissInstallState = onDismissInstallState,
                    onRefreshStore = if (enabled) onRefresh else null,
                )
            }
        }
    }
}
