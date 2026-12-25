package dev.paperreader.app.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.paperreader.app.R
import dev.paperreader.app.ui.ProviderFailureKind
import dev.paperreader.app.ui.ProviderSearchFailure
import dev.paperreader.app.ui.ProviderSearchStatus
import dev.paperreader.app.ui.ProviderSearchUiState
import dev.paperreader.app.ui.SavedSearchActionKey
import dev.paperreader.app.ui.SavedSearchActionUiState
import dev.paperreader.app.ui.SavedSearchCreateFailure
import dev.paperreader.app.ui.components.PaperFilterChip
import dev.paperreader.app.ui.components.PaperMetaRow
import dev.paperreader.app.ui.components.PaperSecondaryButton
import dev.paperreader.app.ui.components.PaperSurface
import dev.paperreader.app.ui.components.PaperTextButton
import dev.paperreader.app.ui.components.displayAuthorName
import dev.paperreader.app.ui.components.paperTrailingScrollFade
import dev.paperreader.app.ui.model.SearchPaperUi
import dev.paperreader.app.ui.model.displayValue
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.theme.PaperIcon
import dev.paperreader.app.ui.theme.PaperIconKey
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.logic.domain.SavedSearchFeed
import dev.paperreader.logic.domain.normalizeSavedSearchQuery

internal const val MAX_VISIBLE_RECENT_SEARCHES = 5

@Composable
internal fun ProviderFailureRow(
    failure: ProviderSearchFailure,
    onRetry: (() -> Unit)?,
) {
    PaperSurface(contentPadding = PaddingValues(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            PaperIcon(PaperIconKey.ERROR, contentDescription = null, tint = PaperTheme.tokens.danger)
            Text(
                text = when (failure.kind) {
                    ProviderFailureKind.RATE_LIMITED -> failure.retryAfterMillis?.let { retryAfterMillis ->
                        stringResource(
                            R.string.provider_rate_limited_retry,
                            failure.providerName,
                            ((retryAfterMillis + 999L) / 1_000L).coerceAtLeast(1L),
                        )
                    } ?: stringResource(R.string.provider_rate_limited, failure.providerName)
                    ProviderFailureKind.UNAVAILABLE -> stringResource(
                        R.string.search_provider_unreachable,
                        failure.providerName,
                    )
                    ProviderFailureKind.INVALID_RESPONSE -> stringResource(R.string.provider_invalid_response, failure.providerName)
                },
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = PaperTheme.tokens.ink,
            )
            onRetry?.let { retry ->
                PaperSecondaryButton(onClick = retry) { Text(stringResource(R.string.search_retry)) }
            }
        }
    }
}

@Composable
internal fun SearchResultCard(
    result: SearchPaperUi,
    saving: Boolean,
    savedWorkId: String?,
    saveFailed: Boolean,
    onPreview: () -> Unit,
    onSave: () -> Unit,
    onOpen: (String) -> Unit,
) {
    val previewDescription = stringResource(R.string.search_preview_open, result.title)
    PaperSurface(contentPadding = PaddingValues(0.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onPreview)
                .semantics { contentDescription = previewDescription }
                .padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 12.dp),
        ) {
            PaperMetaRow(
                source = result.sourceDisplayNames.joinToString(),
                year = (result.publishedDate?.year ?: result.publicationYear)?.toString(),
                identifier = result.primaryIdentifier?.displayValue(),
            )
            Spacer(Modifier.height(8.dp))
            Text(result.title, style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(
                result.authors.joinToString(transform = ::displayAuthorName).ifBlank { stringResource(R.string.unknown_authors) },
                style = MaterialTheme.typography.bodyMedium,
                color = PaperTheme.tokens.inkMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            result.abstractText?.let { abstractText ->
                Spacer(Modifier.height(10.dp))
                Text(
                    abstractText,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = PaperTheme.tokens.inkMuted,
                )
            }
        }
        HorizontalDivider(
            thickness = 1.dp,
            color = PaperTheme.tokens.border.copy(alpha = 0.14f),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (savedWorkId == null) {
                    PaperSecondaryButton(onClick = onSave, enabled = !saving) {
                        if (saving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = PaperTheme.tokens.ink,
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.size(8.dp))
                        }
                        Text(stringResource(if (saving) R.string.saving_paper else R.string.save_paper))
                    }
                } else {
                    PaperSecondaryButton(onClick = { onOpen(savedWorkId) }) {
                        PaperIcon(
                            PaperIconKey.DONE,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.size(6.dp))
                        Text(stringResource(R.string.open_saved_paper))
                    }
                }
            }
            if (saveFailed) {
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.save_failed), color = PaperTheme.tokens.danger)
            }
        }
    }
}

@Composable
internal fun SearchProviderFilters(
    providers: List<ProviderSearchUiState>,
    selectedProviderId: String?,
    onlySourcesWithResults: Boolean,
    onProviderSelected: (String?) -> Unit,
    onAvailabilityFilterSelected: (Boolean) -> Unit,
) {
    val rowState = rememberLazyListState()
    val clearFilter = {
        rowState.requestScrollToItem(0)
        onProviderSelected(null)
    }
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        LazyRow(
            modifier = Modifier
                .weight(1f)
                .selectableGroup()
                .paperTrailingScrollFade(rowState, PaperTheme.tokens.canvas, width = 28.dp),
            state = rowState,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "all-sources", contentType = "filter-chip") {
                PaperFilterChip(
                    text = stringResource(R.string.search_filter_all),
                    selected = selectedProviderId == null && !onlySourcesWithResults,
                    onClick = clearFilter,
                )
            }
            item(key = "has-results", contentType = "filter-chip") {
                PaperFilterChip(
                    text = stringResource(R.string.search_filter_has_results),
                    selected = onlySourcesWithResults,
                    onClick = { onAvailabilityFilterSelected(!onlySourcesWithResults) },
                )
            }
            itemsIndexed(
                items = providers,
                key = { _, provider -> provider.providerId },
                contentType = { _, _ -> "provider-filter-chip" },
            ) { index, provider ->
                PaperFilterChip(
                    text = when (provider.status) {
                        ProviderSearchStatus.SEARCHING ->
                            stringResource(R.string.search_provider_searching, provider.providerName)
                        ProviderSearchStatus.READY ->
                            stringResource(
                                R.string.search_provider_ready,
                                provider.providerName,
                                provider.resultCount,
                            )
                        ProviderSearchStatus.FAILED ->
                            stringResource(R.string.search_provider_failed, provider.providerName)
                    },
                    selected = selectedProviderId == provider.providerId,
                    onClick = {
                        rowState.requestScrollToItem(index + 2)
                        onProviderSelected(provider.providerId)
                    },
                )
            }
        }
        if (selectedProviderId != null || onlySourcesWithResults) {
            IconButton(onClick = clearFilter, modifier = Modifier.size(48.dp)) {
                PaperIcon(PaperIconKey.CLOSE, contentDescription = stringResource(R.string.search_clear_filter))
            }
        }
    }
}

@Composable
internal fun RecentSearches(
    queries: List<String>,
    onSelect: (String) -> Unit,
) {
    if (queries.isEmpty()) return
    PaperSurface(contentPadding = PaddingValues(0.dp)) {
        Text(
            stringResource(R.string.search_recent_title),
            modifier = Modifier.padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 6.dp),
            style = MaterialTheme.typography.titleMedium,
        )
        queries.forEachIndexed { index, recentQuery ->
            if (index > 0) {
                HorizontalDivider(
                    thickness = 1.dp,
                    color = PaperTheme.tokens.border.copy(alpha = 0.16f),
                )
            }
            val recentQueryDescription = stringResource(R.string.search_recent_query, recentQuery)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { onSelect(recentQuery) }
                    .semantics {
                        contentDescription = recentQueryDescription
                    }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PaperIcon(PaperIconKey.HISTORY, contentDescription = null, tint = PaperTheme.tokens.inkMuted)
                Text(
                    text = recentQuery,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                PaperIcon(PaperIconKey.FORWARD, contentDescription = null, tint = PaperTheme.tokens.inkMuted)
            }
        }
    }
}

@Composable
internal fun SavedSearchDiscoverAction(
    query: String,
    searches: LoadState<List<SavedSearchFeed>>,
    providerIds: Set<String>,
    actions: SavedSearchActionUiState,
    onSaveSearch: (String) -> Unit,
    onOpenUpdates: () -> Unit,
) {
    val normalized = normalizeSavedSearchQuery(query).orEmpty()
    val actionKey = SavedSearchActionKey(
        queryText = normalized,
        providerIds = providerIds.map(String::lowercase).distinct().sorted(),
    )
    val existingId = if (searches is LoadState.Ready) {
        searches.value.firstOrNull { feed ->
            feed.search.queryText == normalized &&
                feed.search.sources.map { it.providerId.lowercase() }.distinct().sorted() == actionKey.providerIds
        }?.search?.id?.value
    } else {
        actions.createdSearchIds[actionKey]
    }
    val creating = actionKey in actions.creatingSearches
    PaperSurface(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.save_search_title),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    pluralStringResource(
                        R.plurals.save_search_provider_count,
                        providerIds.size,
                        providerIds.size,
                    ),
                    color = PaperTheme.tokens.inkMuted,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (existingId == null) {
                PaperTextButton(
                    onClick = { onSaveSearch(query) },
                    enabled = !creating && normalized.isNotEmpty() && providerIds.isNotEmpty(),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    if (creating) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = PaperTheme.tokens.ink,
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.size(8.dp))
                    }
                    Text(stringResource(if (creating) R.string.saving_search else R.string.save_search_action))
                }
            } else {
                PaperTextButton(
                    onClick = onOpenUpdates,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(stringResource(R.string.view_saved_search))
                }
            }
        }
        actions.createFailures[actionKey]?.let { failure ->
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(
                    when (failure) {
                        SavedSearchCreateFailure.INVALID_QUERY -> R.string.saved_search_invalid_query
                        SavedSearchCreateFailure.NO_PROVIDERS -> R.string.saved_search_no_providers
                        SavedSearchCreateFailure.STORAGE -> R.string.saved_search_action_failed
                    },
                ),
                color = PaperTheme.tokens.danger,
            )
        }
    }
}
