package dev.paperreader.app.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.paperreader.app.R
import dev.paperreader.app.ui.ProviderSearchFailure
import dev.paperreader.app.ui.ProviderSearchStatus
import dev.paperreader.app.ui.ProviderSearchUiState
import dev.paperreader.app.ui.SavedSearchActionUiState
import dev.paperreader.app.ui.SearchUiState
import dev.paperreader.app.ui.components.PaperAppBarTitle
import dev.paperreader.app.ui.components.PaperLabel
import dev.paperreader.app.ui.components.PaperPrimaryButton
import dev.paperreader.app.ui.components.PaperSecondaryButton
import dev.paperreader.app.ui.components.PaperSectionHeader
import dev.paperreader.app.ui.components.PaperStatePanel
import dev.paperreader.app.ui.components.openUriSafely
import dev.paperreader.app.ui.components.paperTextFieldColors
import dev.paperreader.app.ui.model.SearchPaperUi
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.theme.PaperIcon
import dev.paperreader.app.ui.theme.PaperIconKey
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.app.ui.theme.primaryForeground
import dev.paperreader.logic.domain.SavedSearchFeed

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    state: SearchUiState,
    onSearch: (String) -> Unit,
    onClear: () -> Unit,
    onSave: (SearchPaperUi) -> Unit,
    onOpenPaper: (String) -> Unit,
    savedSearches: LoadState<List<SavedSearchFeed>> = LoadState.Ready(emptyList()),
    savedSearchActions: SavedSearchActionUiState = SavedSearchActionUiState(),
    onSaveSearch: (String) -> Unit = {},
    onOpenUpdates: () -> Unit = {},
    onSearchGoogle: (String) -> Unit = {},
    onOpenSources: () -> Unit = {},
) {
    var query by rememberSaveable(state.submittedQuery) {
        mutableStateOf(state.submittedQuery.orEmpty())
    }
    var previewKey by rememberSaveable(state.submittedQuery) { mutableStateOf<String?>(null) }
    var previewLinkFailed by rememberSaveable(state.submittedQuery, previewKey) { mutableStateOf(false) }
    var requestedProviderId by rememberSaveable(state.submittedQuery) { mutableStateOf<String?>(null) }
    var onlySourcesWithResults by rememberSaveable(state.submittedQuery) { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val density = LocalDensity.current
    val uriHandler = LocalUriHandler.current
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    var searchFieldHeightPx by remember { mutableIntStateOf(0) }
    val searchFieldHeight = if (searchFieldHeightPx == 0) 56.dp else with(density) { searchFieldHeightPx.toDp() }
    val previewResult = remember(state.results, previewKey) {
        state.results.firstOrNull { it.key == previewKey }
    }
    val eligibleProviderIds = remember(state.providerStates, onlySourcesWithResults) {
        state.providerStates
            .filter { !onlySourcesWithResults || it.resultCount > 0 }
            .map(ProviderSearchUiState::providerId)
            .toSet()
    }
    val selectedProvider = state.providerStates.firstOrNull { it.providerId == requestedProviderId }
    val selectedProviderId = selectedProvider?.providerId
    val pendingProvider = selectedProvider?.takeIf { it.status == ProviderSearchStatus.SEARCHING }
    val visibleResults = remember(state.results, selectedProviderId, onlySourcesWithResults, eligibleProviderIds) {
        state.results.filter { result ->
            val matchesProvider = selectedProviderId == null || selectedProviderId in result.sources
            val matchesAvailability = !onlySourcesWithResults || result.sources.any(eligibleProviderIds::contains)
            matchesProvider && matchesAvailability
        }
    }
    val submitSearch = {
        if (query.isNotBlank() && !state.running) {
            focusManager.clearFocus(force = true)
            onSearch(query)
        }
    }
    previewResult?.let { result ->
        SearchPreviewSheet(
            result = result,
            saving = result.key in state.savingKeys,
            savedWorkId = state.savedWorkIds[result.key],
            saveFailed = result.key in state.saveFailedKeys,
            linkOpenFailed = previewLinkFailed,
            onDismiss = { previewKey = null },
            onSave = { onSave(result) },
            onOpenSaved = { workId ->
                previewKey = null
                onOpenPaper(workId)
            },
            onOpenUrl = { url ->
                previewLinkFailed = !uriHandler.openUriSafely(url)
            },
        )
    }
    val searchActionDescription = stringResource(
        if (state.running) R.string.searching_title else R.string.search_submit,
    )
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                modifier = Modifier.paperScrolledHeaderRule(scrollBehavior),
                title = { PaperAppBarTitle(stringResource(R.string.discover_title)) },
                scrollBehavior = scrollBehavior,
                colors = topBarColors(),
            )
        },
        containerColor = PaperTheme.tokens.canvas,
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top,
            ) {
                OutlinedTextField(
                    colors = paperTextFieldColors(),
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .weight(1f)
                        .onSizeChanged { searchFieldHeightPx = it.height },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.search_label)) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    query = ""
                                    onClear()
                                },
                            ) {
                                PaperIcon(
                                    PaperIconKey.CLOSE,
                                    contentDescription = stringResource(R.string.search_clear),
                                )
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Search,
                    ),
                    keyboardActions = KeyboardActions(onSearch = { submitSearch() }),
                )
                PaperPrimaryButton(
                    onClick = submitSearch,
                    enabled = query.isNotBlank() && !state.running,
                    contentDescription = searchActionDescription,
                    modifier = Modifier.size(
                        width = 64.dp,
                        height = searchFieldHeight + PaperTheme.tokens.shadowOffset,
                    ),
                ) {
                    if (state.running) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = PaperTheme.tokens.ink,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        PaperIcon(
                            PaperIconKey.SEARCH,
                            contentDescription = null,
                        )
                    }
                }
            }
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
            if (state.running && state.results.isNotEmpty() && pendingProvider == null) {
                item(contentType = "progress") {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(PaperTheme.tokens.cornerRadius / 2)),
                        color = PaperTheme.tokens.primaryForeground,
                        trackColor = PaperTheme.tokens.surfaceMuted,
                    )
                }
            }
            if (state.providerStates.size > 1) {
                item(contentType = "provider-filters") {
                    SearchProviderFilters(
                        providers = state.providerStates,
                        selectedProviderId = selectedProviderId,
                        onlySourcesWithResults = onlySourcesWithResults,
                        onProviderSelected = { providerId ->
                            requestedProviderId = providerId
                            onlySourcesWithResults = false
                        },
                        onAvailabilityFilterSelected = {
                            onlySourcesWithResults = it
                            requestedProviderId = null
                        },
                    )
                }
            }
            items(
                state.failures,
                key = ProviderSearchFailure::providerId,
                contentType = { "provider-failure" },
            ) { failure ->
                ProviderFailureRow(
                    failure = failure,
                    onRetry = state.submittedQuery?.let { submittedQuery -> { onSearch(submittedQuery) } },
                )
            }
            if (state.submittedQuery == null && state.recentQueries.isNotEmpty()) {
                item(contentType = "recent-searches") {
                    val filteredRecentQueries = remember(state.recentQueries, query) {
                        val trimmed = query.trim()
                        state.recentQueries.filter { recentQuery ->
                            trimmed.isEmpty() || recentQuery.contains(trimmed, ignoreCase = true)
                        }.take(MAX_VISIBLE_RECENT_SEARCHES)
                    }
                    RecentSearches(
                        queries = filteredRecentQueries,
                        onSelect = { recentQuery ->
                            query = recentQuery
                            submitSearch()
                        },
                    )
                }
            }
            state.submittedQuery?.takeIf { state.providerIds.isNotEmpty() }?.let { submittedQuery ->
                item(contentType = "saved-search-action") {
                    SavedSearchDiscoverAction(
                        query = submittedQuery,
                        searches = savedSearches,
                        providerIds = state.providerIds,
                        actions = savedSearchActions,
                        onSaveSearch = onSaveSearch,
                        onOpenUpdates = onOpenUpdates,
                    )
                }
            }
            when {
                state.submittedQuery == null && !state.hasEnabledSources -> item(contentType = "state-panel") {
                    PaperStatePanel(
                        title = stringResource(R.string.search_no_sources_title),
                        body = stringResource(R.string.search_no_sources_body),
                        icon = PaperIconKey.PUBLIC,
                        actionLabel = stringResource(R.string.search_no_sources_action),
                        onAction = onOpenSources,
                        compact = true,
                    )
                }

                state.submittedQuery == null -> if (state.recentQueries.isEmpty()) {
                    item(contentType = "state-panel") {
                        PaperStatePanel(
                            title = stringResource(R.string.search_start_title),
                            body = stringResource(R.string.search_start_body),
                            icon = PaperIconKey.SEARCH,
                            compact = true,
                        )
                    }
                }

                state.running && (state.results.isEmpty() || pendingProvider != null) -> item(contentType = "state-panel") {
                    PaperStatePanel(
                        title = stringResource(R.string.searching_title),
                        body = if (pendingProvider != null) {
                            stringResource(R.string.search_provider_searching, pendingProvider.providerName)
                        } else {
                            pluralStringResource(
                                R.plurals.searching_provider_count,
                                state.providerCount,
                                state.providerCount,
                            )
                        },
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        loading = true,
                        compact = true,
                    )
                }

                !state.running && state.results.isEmpty() && state.failures.isNotEmpty() -> item(
                    contentType = "state-panel",
                ) {
                    PaperStatePanel(
                        title = stringResource(R.string.search_failed_title),
                        body = stringResource(R.string.search_failed_body),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        icon = PaperIconKey.ERROR,
                        compact = true,
                    )
                    state.submittedQuery.let { submittedQuery ->
                        PaperSecondaryButton(
                            onClick = { onSearchGoogle(submittedQuery) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            PaperIcon(PaperIconKey.SEARCH, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(R.string.search_google_in_app))
                        }
                    }
                }

                !state.running && state.results.isEmpty() && state.providerCount == 0 -> item(
                    contentType = "state-panel",
                ) {
                    PaperStatePanel(
                        title = stringResource(R.string.search_no_sources_title),
                        body = stringResource(R.string.search_no_sources_body),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        icon = PaperIconKey.PUBLIC,
                        actionLabel = stringResource(R.string.search_no_sources_action),
                        onAction = onOpenSources,
                        compact = true,
                    )
                }

                !state.running && state.results.isEmpty() -> item(contentType = "state-panel") {
                    PaperStatePanel(
                        title = stringResource(R.string.search_no_results_title),
                        body = stringResource(R.string.search_no_results_body),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        icon = PaperIconKey.SEARCH,
                        compact = true,
                    )
                    state.submittedQuery.let { submittedQuery ->
                        PaperSecondaryButton(
                            onClick = { onSearchGoogle(submittedQuery) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            PaperIcon(PaperIconKey.SEARCH, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(R.string.search_google_in_app))
                        }
                    }
                }

                visibleResults.isEmpty() && state.results.isNotEmpty() -> item(contentType = "state-panel") {
                    PaperStatePanel(
                        title = stringResource(R.string.search_filter_no_results_title),
                        body = stringResource(R.string.search_filter_no_results_body),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        icon = PaperIconKey.SEARCH,
                        actionLabel = stringResource(R.string.search_filter_all),
                        onAction = {
                            requestedProviderId = null
                            onlySourcesWithResults = false
                        },
                        compact = true,
                    )
                }

                else -> {
                    item(contentType = "section-header") {
                        PaperSectionHeader(
                            title = stringResource(R.string.search_results_title),
                            action = {
                                PaperLabel(
                                    pluralStringResource(
                                        R.plurals.search_results_count,
                                        visibleResults.size,
                                        visibleResults.size,
                                    ),
                                )
                            },
                        )
                    }
                    items(
                        visibleResults,
                        key = SearchPaperUi::key,
                        contentType = { "search-result" },
                    ) { result ->
                        SearchResultCard(
                            result = result,
                            saving = result.key in state.savingKeys,
                            savedWorkId = state.savedWorkIds[result.key],
                            saveFailed = result.key in state.saveFailedKeys,
                            onPreview = { previewKey = result.key },
                            onSave = { onSave(result) },
                            onOpen = onOpenPaper,
                        )
                    }
                }
            }
        }
    }
}
}
