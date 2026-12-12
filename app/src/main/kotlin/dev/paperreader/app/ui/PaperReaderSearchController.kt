package dev.paperreader.app.ui

import androidx.compose.runtime.Immutable
import dev.paperreader.app.settings.PaperReaderPreferences
import dev.paperreader.app.ui.model.PaperUi
import dev.paperreader.app.ui.model.SearchPaperUi
import dev.paperreader.app.ui.model.buildLibraryExactKeyIndex
import dev.paperreader.app.ui.model.persistedSavedWorkIdsFromIndex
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
    private val library: StateFlow<LoadState<List<PaperUi>>>,
) {
    private val mutableSearch = MutableStateFlow(SearchUiState())
    val search: StateFlow<SearchUiState> = mutableSearch
    private var searchJob: Job? = null
    private var searchGeneration = 0L
    private var libraryExactKeyIndex: Map<String, String> = emptyMap()
    private val newlySavedWorkIds = linkedMapOf<String, String>()

    init {
        scope.launch {
            library.collect { state ->
                if (state !is LoadState.Ready) return@collect
                val papers = state.value
                val liveWorkIds = papers.mapTo(hashSetOf(), PaperUi::id)
                newlySavedWorkIds.entries.removeAll { (_, workId) -> workId !in liveWorkIds }
                val index = withContext(Dispatchers.Default) { buildLibraryExactKeyIndex(papers) }
                libraryExactKeyIndex = index
                val current = mutableSearch.value
                if (current.results.isNotEmpty()) {
                    mutableSearch.value = current.copy(savedWorkIds = savedWorkIdsFor(current.results))
                }
            }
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
        val recentQueries = listOf(submitted) + mutableSearch.value.recentQueries.filterNot {
            it.equals(submitted, ignoreCase = true)
        }
        mutableSearch.value = SearchUiState(
            submittedQuery = submitted,
            running = true,
            recentQueries = recentQueries.take(8),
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
                                    SearchResultClusterer.cluster(records.toList()),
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
        mutableSearch.value = SearchUiState(recentQueries = mutableSearch.value.recentQueries)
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
                throw cancelled
            } catch (_: Exception) {
                mutableSearch.value = mutableSearch.value.copy(
                    savingKeys = mutableSearch.value.savingKeys - result.key,
                    saveFailedKeys = mutableSearch.value.saveFailedKeys + result.key,
                )
            }
        }
    }

    private fun savedWorkIdsFor(results: List<SearchPaperUi>): Map<String, String> {
        if (results.isEmpty()) return emptyMap()
        val persisted = persistedSavedWorkIdsFromIndex(results, libraryExactKeyIndex)
        if (newlySavedWorkIds.isEmpty()) return persisted
        val resultKeys = results.mapTo(hashSetOf(), SearchPaperUi::key)
        return persisted + newlySavedWorkIds.filterKeys(resultKeys::contains)
    }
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
