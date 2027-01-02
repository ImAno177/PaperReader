package dev.paperreader.app.ui

import androidx.compose.runtime.Immutable
import dev.paperreader.app.settings.PaperReaderPreferences
import dev.paperreader.app.ui.model.SavedPaperIndex
import dev.paperreader.app.ui.model.SearchPaperUi
import dev.paperreader.app.ui.model.toSearchPaperUi
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.logic.PaperReaderLogic
import dev.paperreader.logic.provider.PaperSearchQuery
import dev.paperreader.logic.provider.ProviderException
import dev.paperreader.logic.provider.ProviderManagerState
import dev.paperreader.logic.provider.RemotePaper
import dev.paperreader.logic.usecase.FederatedSearchEvent
import dev.paperreader.logic.usecase.SearchResultCluster
import dev.paperreader.logic.usecase.SearchResultClusterer
import dev.paperreader.logic.usecase.SearchResultRanker
import java.util.concurrent.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ProviderFailureKind {
    RATE_LIMITED,
    UNAVAILABLE,
    INVALID_RESPONSE,
}

@Immutable
data class ProviderSearchFailure(
    val providerId: String,
    val providerName: String,
    val kind: ProviderFailureKind,
    val retryAfterMillis: Long? = null,
)

enum class ProviderSearchStatus {
    SEARCHING,
    READY,
    FAILED,
}

@Immutable
data class ProviderSearchUiState(
    val providerId: String,
    val providerName: String,
    val status: ProviderSearchStatus = ProviderSearchStatus.SEARCHING,
    val resultCount: Int = 0,
    val failure: ProviderSearchFailure? = null,
)

@Immutable
data class SearchUiState(
    val submittedQuery: String? = null,
    val running: Boolean = false,
    val providerCount: Int = 0,
    val providerIds: Set<String> = emptySet(),
    val providerStates: List<ProviderSearchUiState> = emptyList(),
    val recentQueries: List<String> = emptyList(),
    val hasEnabledSources: Boolean = true,
    val results: List<SearchPaperUi> = emptyList(),
    val failures: List<ProviderSearchFailure> = emptyList(),
    val savingKeys: Set<String> = emptySet(),
    val savedWorkIds: Map<String, String> = emptyMap(),
    val saveFailedKeys: Set<String> = emptySet(),
)

internal class PaperReaderSearchController(
    private val logic: PaperReaderLogic,
    private val scope: CoroutineScope,
    private val providers: StateFlow<ProviderManagerState>,
    private val preferences: PaperReaderPreferences,
    library: Flow<LoadState<SavedPaperIndex>> = emptyFlow(),
) {
    private val mutableSearch = MutableStateFlow(SearchUiState())
    val search: StateFlow<SearchUiState> = mutableSearch
    private var searchJob: Job? = null
    private var searchGeneration = 0L
    private var savedLibrary = SavedPaperIndex(emptyMap())
    private val newlySavedWorkIds = linkedMapOf<String, String>()

    init {
        scope.launch {
            library.collect { state ->
                if (state !is LoadState.Ready) return@collect
                savedLibrary = state.value
                val liveWorkIds = savedLibrary.workIds
                newlySavedWorkIds.entries.removeAll { (_, workId) -> workId !in liveWorkIds }
                val current = mutableSearch.value
                if (current.results.isNotEmpty()) {
                    mutableSearch.value = current.copy(savedWorkIds = savedWorkIdsFor(current.results))
                }
            }
        }
        scope.launch {
            providers
                .map { state -> state.installed.any { it.descriptor.id !in state.disabledProviderIds } }
                .distinctUntilChanged()
                .collect { enabled -> mutableSearch.value = mutableSearch.value.copy(hasEnabledSources = enabled) }
        }
        scope.launch {
            preferences.recentSearchQueries.collect { queries ->
                mutableSearch.value = mutableSearch.value.copy(recentQueries = queries)
            }
        }
    }

    fun search(query: String) {
        val submitted = query.trim()
        if (submitted.isEmpty()) return
        val generation = ++searchGeneration
        searchJob?.cancel()
        val current = mutableSearch.value
        val recentQueries = listOf(submitted) + current.recentQueries.filterNot {
            it.equals(submitted, ignoreCase = true)
        }
        mutableSearch.value = SearchUiState(
            submittedQuery = submitted,
            running = true,
            recentQueries = recentQueries.take(8),
            hasEnabledSources = current.hasEnabledSources,
            savingKeys = current.savingKeys,
        )
        scope.launch { preferences.setRecentSearchQueries(recentQueries) }
        val providerNames = providers.value.installed.associate {
            it.descriptor.id to it.descriptor.displayName
        }
        searchJob = scope.launch {
            val records = mutableListOf<RemotePaper>()
            val failures = linkedMapOf<String, ProviderSearchFailure>()
            try {
                logic.useCases.searchPapers.subscribe(PaperSearchQuery(submitted)).collect { event ->
                    if (generation != searchGeneration) return@collect
                    when (event) {
                        is FederatedSearchEvent.Started -> mutableSearch.value = mutableSearch.value.copy(
                            providerCount = event.providerCount,
                            providerIds = event.providerIds,
                            providerStates = event.providerIds
                                .sorted()
                                .map { providerId ->
                                    ProviderSearchUiState(
                                        providerId = providerId,
                                        providerName = providerNames[providerId] ?: providerId,
                                    )
                                },
                        )

                        is FederatedSearchEvent.PageReceived -> {
                            records += event.page.items
                            val rankedResults = withContext(Dispatchers.Default) {
                                SearchResultRanker.rank(
                                    submitted,
                                    SearchResultClusterer.cluster(records),
                                ).map { it.toSearchPaperUi(providerNames) }
                            }
                            if (generation == searchGeneration) {
                                val current = mutableSearch.value
                                mutableSearch.value = current.copy(
                                    providerStates = current.providerStates.map { provider ->
                                        if (provider.providerId == event.providerId) {
                                            provider.copy(
                                                status = ProviderSearchStatus.READY,
                                                resultCount = records.count { it.providerId == event.providerId },
                                            )
                                        } else {
                                            provider
                                        }
                                    },
                                    results = rankedResults,
                                    savedWorkIds = savedWorkIdsFor(rankedResults),
                                )
                            }
                        }

                        is FederatedSearchEvent.ProviderFailed -> {
                            val providerName = providers.value.installed
                                .firstOrNull { it.descriptor.id == event.providerId }
                                ?.descriptor
                                ?.displayName
                                ?: event.providerId
                            failures[event.providerId] = event.error.toUiFailure(event.providerId, providerName)
                            mutableSearch.value = mutableSearch.value.copy(
                                providerStates = mutableSearch.value.providerStates.map { provider ->
                                    if (provider.providerId == event.providerId) {
                                        provider.copy(
                                            status = ProviderSearchStatus.FAILED,
                                            failure = failures[event.providerId],
                                        )
                                    } else {
                                        provider
                                    }
                                },
                                failures = failures.values.toList(),
                            )
                        }

                        is FederatedSearchEvent.Finished -> Unit
                    }
                }
            } finally {
                if (generation == searchGeneration) {
                    mutableSearch.value = mutableSearch.value.copy(running = false)
                }
            }
        }
    }

    fun clearSearch() {
        searchGeneration += 1
        searchJob?.cancel()
        val current = mutableSearch.value
        mutableSearch.value = SearchUiState(
            recentQueries = current.recentQueries,
            hasEnabledSources = current.hasEnabledSources,
            savingKeys = current.savingKeys,
        )
    }

    fun save(result: SearchPaperUi) {
        val current = mutableSearch.value
        if (result.key in current.savingKeys || result.key in current.savedWorkIds) return
        mutableSearch.value = current.copy(
            savingKeys = current.savingKeys + result.key,
            saveFailedKeys = current.saveFailedKeys - result.key,
        )
        scope.launch {
            try {
                val workId = logic.useCases.saveSearchResult.await(SearchResultCluster(result.records))
                newlySavedWorkIds[result.key] = workId.value
                val latest = mutableSearch.value
                mutableSearch.value = latest.copy(
                    savingKeys = latest.savingKeys - result.key,
                    savedWorkIds = savedWorkIdsFor(latest.results),
                )
            } catch (cancelled: CancellationException) {
                val latest = mutableSearch.value
                mutableSearch.value = latest.copy(savingKeys = latest.savingKeys - result.key)
                throw cancelled
            } catch (_: Exception) {
                val latest = mutableSearch.value
                val showFailure = result.key !in latest.savedWorkIds && latest.results.any { it.key == result.key }
                mutableSearch.value = latest.copy(
                    savingKeys = latest.savingKeys - result.key,
                    saveFailedKeys = if (showFailure) latest.saveFailedKeys + result.key else latest.saveFailedKeys,
                )
            }
        }
    }

    private fun savedWorkIdsFor(results: List<SearchPaperUi>): Map<String, String> =
        savedLibrary.savedWorkIdsFor(results, newlySavedWorkIds)
}

private fun ProviderException.toUiFailure(
    providerId: String,
    providerName: String,
): ProviderSearchFailure = when (this) {
    is ProviderException.RateLimited -> ProviderSearchFailure(
        providerId = providerId,
        providerName = providerName,
        kind = ProviderFailureKind.RATE_LIMITED,
        retryAfterMillis = retryAfterMillis,
    )

    is ProviderException.InvalidResponse -> ProviderSearchFailure(
        providerId = providerId,
        providerName = providerName,
        kind = ProviderFailureKind.INVALID_RESPONSE,
    )
    is ProviderException.Unavailable -> ProviderSearchFailure(
        providerId = providerId,
        providerName = providerName,
        kind = ProviderFailureKind.UNAVAILABLE,
    )
}
