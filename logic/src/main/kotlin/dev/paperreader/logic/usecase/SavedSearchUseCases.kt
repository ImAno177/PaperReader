package dev.paperreader.logic.usecase

import dev.paperreader.logic.domain.SavedSearch
import dev.paperreader.logic.domain.SavedSearchFailure
import dev.paperreader.logic.domain.SavedSearchFailureKind
import dev.paperreader.logic.domain.SavedSearchFeed
import dev.paperreader.logic.domain.SavedSearchHitId
import dev.paperreader.logic.domain.SavedSearchId
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.domain.repository.CreateSavedSearchResult
import dev.paperreader.logic.domain.repository.DeleteSavedSearchResult
import dev.paperreader.logic.domain.repository.LibraryRepository
import dev.paperreader.logic.domain.repository.SavedSearchRepository
import dev.paperreader.logic.provider.PaperSearchQuery
import dev.paperreader.logic.provider.ProviderException
import dev.paperreader.logic.provider.ProviderManager
import dev.paperreader.logic.provider.SearchSort
import java.time.Clock
import java.time.Instant
import java.util.concurrent.CancellationException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.supervisorScope

class ObserveSavedSearches(private val repository: SavedSearchRepository) {
    fun subscribe(): Flow<List<SavedSearchFeed>> = repository.feeds
}

class CreateSavedSearch(private val repository: SavedSearchRepository) {
    suspend fun await(
        queryText: String,
        providerIds: Set<String>,
    ): CreateSavedSearchResult = repository.create(queryText, providerIds)
}

class DeleteSavedSearch(private val repository: SavedSearchRepository) {
    suspend fun await(id: SavedSearchId): DeleteSavedSearchResult = repository.delete(id)
}

sealed interface RefreshSavedSearchResult {
    data class Completed(
        val succeededProviders: Int,
        val failedProviders: Int,
        val newlyUnread: Int,
        val transientFailures: Int = 0,
    ) : RefreshSavedSearchResult

    data object NotFound : RefreshSavedSearchResult
}

class RefreshSavedSearch(
    private val repository: SavedSearchRepository,
    private val providers: ProviderManager,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val lastCheckEpochMillis = AtomicLong(Long.MIN_VALUE)

    private val deadlines = ConcurrentHashMap<String, Instant>()

    suspend fun await(id: SavedSearchId): RefreshSavedSearchResult {
        loadRetryDeadlines()
        return refresh(id)
    }

    internal suspend fun loadRetryDeadlines() {
        val now = clock.instant()
        deadlines.forEach { (provider, deadline) ->
            if (deadline <= now) deadlines.remove(provider, deadline)
        }
        repository.getRetryDeadlines().forEach { (provider, deadline) ->
            if (deadline > now) deadlines.merge(provider, deadline, ::maxOf)
        }
    }

    internal suspend fun refresh(id: SavedSearchId): RefreshSavedSearchResult {
        val search = repository.getSearch(id) ?: return RefreshSavedSearchResult.NotFound
        val checkedAt = nextCheckedAt(search.lastCheckedAt)
        val outcomes = supervisorScope {
            search.sources.map { source ->
                async {
                    val deadline = maxOf(
                        deadlines[source.providerId] ?: Instant.MIN,
                        source.failure?.retryAfter ?: Instant.MIN,
                    )
                    if (clock.instant() < deadline) return@async ProviderRefreshOutcome.Deferred
                    refreshProvider(
                        search = search,
                        providerId = source.providerId,
                        checkedAt = checkedAt,
                    )
                }
            }.awaitAll()
        }
        if (repository.getSearch(id)?.createdAt != search.createdAt) return RefreshSavedSearchResult.NotFound
        return RefreshSavedSearchResult.Completed(
            succeededProviders = outcomes.count { it is ProviderRefreshOutcome.Succeeded },
            failedProviders = outcomes.count { it is ProviderRefreshOutcome.Failed },
            transientFailures = outcomes.count { it == ProviderRefreshOutcome.Failed.TRANSIENT },
            newlyUnread = outcomes.sumOf { (it as? ProviderRefreshOutcome.Succeeded)?.newlyUnread ?: 0 },
        )
    }

    private suspend fun refreshProvider(
        search: SavedSearch,
        providerId: String,
        checkedAt: Instant,
    ): ProviderRefreshOutcome {
        val provider = providers.get(providerId)
        if (provider == null) {
            repository.recordFailure(
                search,
                providerId,
                SavedSearchFailure(SavedSearchFailureKind.UNAVAILABLE),
                checkedAt,
            )
            return ProviderRefreshOutcome.Failed.PERMANENT
        }
        val page = try {
            val sort = refreshSort(provider.descriptor.supportedSorts)
            provider.search(PaperSearchQuery(search.queryText, limit = REFRESH_LIMIT, sort = sort))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: ProviderException) {
            val failure = error.toSavedSearchFailure(clock.instant())
            failure.retryAfter?.let { deadlines.merge(providerId, it, ::maxOf) }
            repository.recordFailure(search, providerId, failure, checkedAt)
            return when (error) {
                is ProviderException.InvalidResponse -> ProviderRefreshOutcome.Failed.PERMANENT
                is ProviderException.RateLimited, is ProviderException.Unavailable -> ProviderRefreshOutcome.Failed.TRANSIENT
            }
        } catch (error: Exception) {
            repository.recordFailure(
                search,
                providerId,
                SavedSearchFailure(SavedSearchFailureKind.UNAVAILABLE),
                checkedAt,
            )
            return ProviderRefreshOutcome.Failed.PERMANENT
        }
        val newlyUnread = try {
            repository.recordSuccess(search, providerId, page.items, checkedAt)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IllegalArgumentException) {
            repository.recordFailure(
                search,
                providerId,
                SavedSearchFailure(SavedSearchFailureKind.INVALID_RESPONSE),
                checkedAt,
            )
            return ProviderRefreshOutcome.Failed.PERMANENT
        }
        return ProviderRefreshOutcome.Succeeded(newlyUnread)
    }

    private sealed interface ProviderRefreshOutcome {
        data class Succeeded(val newlyUnread: Int) : ProviderRefreshOutcome
        data object Deferred : ProviderRefreshOutcome
        enum class Failed : ProviderRefreshOutcome { TRANSIENT, PERMANENT }
    }

    private fun nextCheckedAt(persistedLastCheckedAt: Instant?): Instant {
        val clockMillis = clock.instant().toEpochMilli()
        val persistedFloor = persistedLastCheckedAt?.toEpochMilli()?.plus(1L) ?: Long.MIN_VALUE
        return Instant.ofEpochMilli(
            lastCheckEpochMillis.updateAndGet { previous ->
                maxOf(clockMillis, persistedFloor, previous + 1L)
            },
        )
    }

    private companion object {
        const val REFRESH_LIMIT = 20
    }
}

data class RefreshAllSavedSearchesResult(
    val refreshedSearches: Int,
    val succeededProviders: Int,
    val failedProviders: Int,
    val newlyUnread: Int,
    val allAttemptsTransientlyFailed: Boolean = false,
)

class RefreshAllSavedSearches(
    private val repository: SavedSearchRepository,
    private val refreshSavedSearch: RefreshSavedSearch,
) {
    suspend fun await(): RefreshAllSavedSearchesResult {
        var refreshedSearches = 0
        var succeededProviders = 0
        var failedProviders = 0
        var newlyUnread = 0
        var transientFailures = 0
        refreshSavedSearch.loadRetryDeadlines()
        repository.getSearchIds().forEach { id ->
            when (val result = refreshSavedSearch.refresh(id)) {
                is RefreshSavedSearchResult.Completed -> {
                    refreshedSearches += 1
                    succeededProviders += result.succeededProviders
                    failedProviders += result.failedProviders
                    transientFailures += result.transientFailures
                    newlyUnread += result.newlyUnread
                }

                RefreshSavedSearchResult.NotFound -> Unit
            }
        }
        return RefreshAllSavedSearchesResult(
            refreshedSearches = refreshedSearches,
            succeededProviders = succeededProviders,
            failedProviders = failedProviders,
            newlyUnread = newlyUnread,
            allAttemptsTransientlyFailed = succeededProviders == 0 && failedProviders > 0 &&
                transientFailures == failedProviders,
        )
    }
}

class MarkSavedSearchHitRead(private val repository: SavedSearchRepository) {
    suspend fun await(id: SavedSearchHitId): Boolean = repository.markHitRead(id)
}

sealed interface SaveSavedSearchHitResult {
    data class Saved(val workId: WorkId) : SaveSavedSearchHitResult
    data object NotFound : SaveSavedSearchHitResult
}

class SaveSavedSearchHit(
    private val savedSearchRepository: SavedSearchRepository,
    private val libraryRepository: LibraryRepository,
    private val enricher: SavedPaperEnricher = SavedPaperEnricher { listOf(it) },
) {
    suspend fun await(id: SavedSearchHitId): SaveSavedSearchHitResult {
        val hit = savedSearchRepository.getHit(id) ?: return SaveSavedSearchHitResult.NotFound
        val workIds = enricher.enrich(hit.paper).map { libraryRepository.save(it) }
        val workId = workIds.first()
        check(workIds.all { it == workId }) { "Exact saved-search hit enrichment saved multiple works" }
        try {
            savedSearchRepository.linkHit(id, workId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
        }
        return SaveSavedSearchHitResult.Saved(workId)
    }
}

private fun ProviderException.toSavedSearchFailure(receivedAt: Instant): SavedSearchFailure = when (this) {
    is ProviderException.RateLimited -> SavedSearchFailure(
        kind = SavedSearchFailureKind.RATE_LIMITED,
        retryAfter = retryAfterMillis?.let(receivedAt::plusMillis),
    )

    is ProviderException.InvalidResponse -> SavedSearchFailure(SavedSearchFailureKind.INVALID_RESPONSE)
    is ProviderException.Unavailable -> SavedSearchFailure(SavedSearchFailureKind.UNAVAILABLE)
}

private fun refreshSort(supported: Set<SearchSort>): SearchSort =
    if (SearchSort.NEWEST in supported) SearchSort.NEWEST else SearchSort.entries.first(supported::contains)
