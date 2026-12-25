package dev.paperreader.app.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.paperreader.app.R
import dev.paperreader.app.extensions.ExtensionInstallState
import dev.paperreader.app.ui.components.ExtensionReleaseRow
import dev.paperreader.app.ui.components.PaperFilterChip
import dev.paperreader.app.ui.components.PaperSecondaryButton
import dev.paperreader.app.ui.components.PaperStatePanel
import dev.paperreader.app.ui.components.paperTextFieldColors
import dev.paperreader.app.ui.theme.PaperIcon
import dev.paperreader.app.ui.theme.PaperIconKey
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.logic.plugin.ExtensionReleaseKind
import dev.paperreader.logic.plugin.ExtensionStoreRecord
import dev.paperreader.logic.plugin.ExtensionStoreRegistryState
import dev.paperreader.logic.plugin.VerifiedExtensionRelease

internal data class MarketplaceEntry(
    val release: VerifiedExtensionRelease,
    val storeName: String,
)

internal fun marketplaceEntries(
    stores: List<ExtensionStoreRecord>,
    kind: ExtensionReleaseKind?,
    query: String,
): List<MarketplaceEntry> {
    val needle = query.trim()
    return stores
        .flatMap { store -> store.index.releases.map { MarketplaceEntry(it, store.index.displayName) } }
        .filter { (release, storeName) ->
            (kind == null || release.kind == kind) &&
                (release.displayName.contains(needle, ignoreCase = true) ||
                    storeName.contains(needle, ignoreCase = true))
        }
        .sortedWith(
            compareBy<MarketplaceEntry, String>(String.CASE_INSENSITIVE_ORDER) { it.release.displayName }
                .thenBy { it.release.packageName },
        )
}

@Composable
fun MarketplaceScreen(
    extensionStores: ExtensionStoreRegistryState,
    refreshing: Boolean,
    installedVersions: Map<String, Long>,
    blockedPackages: Set<String>,
    installStates: Map<String, ExtensionInstallState>,
    onInstallExtension: (VerifiedExtensionRelease) -> Unit,
    onDismissInstallState: (String) -> Unit,
    onRefresh: () -> Unit,
    onManageStores: () -> Unit,
    onBack: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf<ExtensionReleaseKind?>(null) }
    val entries = remember(extensionStores.stores, kind, query) {
        marketplaceEntries(extensionStores.stores, kind, query)
    }
    val refreshBusy = refreshing || extensionStores.refreshingStoreIds.isNotEmpty()

    MoreBranchScaffold(title = stringResource(R.string.marketplace_title), onBack = onBack) {
        item(key = "marketplace-controls") {
            MarketplaceControls(
                query = query,
                onQueryChange = { query = it },
                kind = kind,
                onKindChange = { kind = it },
                refreshing = refreshBusy,
                onRefresh = onRefresh,
                onManageStores = onManageStores,
            )
        }
        if (extensionStores.issues.isNotEmpty()) {
            item(key = "marketplace-issues") {
                val names = extensionStores.stores.associate { it.index.storeId to it.index.displayName }
                Column(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                    Text(stringResource(R.string.marketplace_store_issues), color = PaperTheme.tokens.danger)
                    extensionStores.issues.forEach { issue ->
                        Text(
                            listOfNotNull(names[issue.storeId], issue.message).joinToString(": "),
                            color = PaperTheme.tokens.inkMuted,
                        )
                    }
                }
            }
        }
        if (entries.isEmpty()) {
            item(key = "marketplace-empty") {
                val catalogEmpty = extensionStores.stores.all { it.index.releases.isEmpty() }
                PaperStatePanel(
                    title = stringResource(
                        if (catalogEmpty) R.string.marketplace_empty_title else R.string.marketplace_no_results,
                    ),
                    body = if (catalogEmpty) stringResource(R.string.marketplace_empty_body) else null,
                    icon = if (catalogEmpty) PaperIconKey.PUBLIC else PaperIconKey.SEARCH,
                    compact = true,
                )
            }
        }
        items(entries, key = { "release:${it.release.packageName}" }) { (release, storeName) ->
            ExtensionReleaseRow(
                release = release,
                installState = installStates[release.packageName],
                blocked = release.packageName in blockedPackages,
                installedVersionCode = installedVersions[release.packageName],
                onInstallExtension = onInstallExtension,
                onDismissInstallState = onDismissInstallState,
                onRefreshStore = if (refreshBusy) null else onRefresh,
                storeName = storeName,
            )
        }
    }
}

@Composable
private fun MarketplaceControls(
    query: String,
    onQueryChange: (String) -> Unit,
    kind: ExtensionReleaseKind?,
    onKindChange: (ExtensionReleaseKind?) -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    onManageStores: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            colors = paperTextFieldColors(),
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(stringResource(R.string.marketplace_search_label)) },
            leadingIcon = { PaperIcon(PaperIconKey.SEARCH, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        PaperIcon(PaperIconKey.CLOSE, contentDescription = stringResource(R.string.search_clear))
                    }
                }
            },
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                null to R.string.marketplace_filter_all,
                ExtensionReleaseKind.SOURCE to R.string.marketplace_filter_sources,
                ExtensionReleaseKind.THEME to R.string.marketplace_filter_themes,
            ).forEach { (option, label) ->
                PaperFilterChip(
                    text = stringResource(label),
                    selected = kind == option,
                    onClick = { onKindChange(option) },
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PaperSecondaryButton(onClick = onManageStores) {
                Text(stringResource(R.string.marketplace_manage_stores))
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onRefresh, enabled = !refreshing) {
                if (refreshing) {
                    val description = stringResource(R.string.refreshing_store)
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp).semantics { contentDescription = description },
                        color = PaperTheme.tokens.ink,
                        strokeWidth = 2.dp,
                    )
                } else {
                    PaperIcon(
                        PaperIconKey.SYNC,
                        contentDescription = stringResource(R.string.marketplace_refresh_all),
                    )
                }
            }
        }
    }
}
