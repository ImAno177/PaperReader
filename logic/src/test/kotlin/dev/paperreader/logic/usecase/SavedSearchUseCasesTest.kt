package dev.paperreader.logic.usecase

import dev.paperreader.logic.domain.SavedSearch
import dev.paperreader.logic.domain.SavedSearchFailure
import dev.paperreader.logic.domain.SavedSearchFailureKind
import dev.paperreader.logic.domain.SavedSearchFeed
import dev.paperreader.logic.domain.SavedSearchHit
import dev.paperreader.logic.domain.SavedSearchHitId
import dev.paperreader.logic.domain.SavedSearchId
import dev.paperreader.logic.domain.SavedSearchSource
import dev.paperreader.logic.domain.CollectionId
import dev.paperreader.logic.domain.LibraryPaper
import dev.paperreader.logic.domain.PaperCollection
import dev.paperreader.logic.domain.ReadingState
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.domain.repository.CreateCollectionResult
import dev.paperreader.logic.domain.repository.CreateSavedSearchResult
import dev.paperreader.logic.domain.repository.DeleteCollectionResult
import dev.paperreader.logic.domain.repository.DeleteSavedSearchResult
import dev.paperreader.logic.domain.repository.LibraryRepository
import dev.paperreader.logic.domain.repository.RemovePaperResult
import dev.paperreader.logic.domain.repository.RenameCollectionResult
import dev.paperreader.logic.domain.repository.SavedSearchRepository
import dev.paperreader.logic.domain.repository.SetPaperCollectionsResult
import dev.paperreader.logic.provider.MutableProviderManager
import dev.paperreader.logic.provider.PaperProvider
import dev.paperreader.logic.provider.PaperSearchQuery
import dev.paperreader.logic.provider.ProviderDescriptor
import dev.paperreader.logic.provider.ProviderException
import dev.paperreader.logic.provider.ProviderPage
import dev.paperreader.logic.provider.RemotePaper
import dev.paperreader.logic.provider.SearchSort
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedSearchUseCasesTest {
    @Test
    fun `manual refresh uses newest real provider pages and isolates typed failures`() = runTest {
        val repository = FakeSavedSearchRepository(feed())
        val successful = RecordingProvider("arxiv") {
            ProviderPage(listOf(RemotePaper("arxiv", "2401.1v1", "Fresh preprint")))
        }
        val limited = RecordingProvider("semanticscholar") {
            throw ProviderException.RateLimited(30_000)
        }
        val now = Instant.parse("2026-08-12T10:00:00Z")
        val useCase = RefreshSavedSearch(
            repository,
            MutableProviderManager(listOf(successful, limited)),
            Clock.fixed(now, ZoneOffset.UTC),
        )

        val result = useCase.await(SEARCH_ID)

        assertEquals(RefreshSavedSearchResult.Completed(1, 1, 2, transientFailures = 1), result)
        assertEquals(SearchSort.NEWEST, successful.query?.sort)
        assertEquals(20, successful.query?.limit)
        assertEquals("graph learning", successful.query?.text)
        assertEquals(
            SavedSearchFailure(
                SavedSearchFailureKind.RATE_LIMITED,
                Instant.parse("2026-08-12T10:00:30Z"),
            ),
            repository.failures.single().failure,
        )
    }

    @Test
    fun `refresh asks a relevance-only provider for relevance instead of failing it`() = runTest {
        val repository = FakeSavedSearchRepository(feed())
        val relevanceOnly = RecordingProvider("arxiv", supportedSorts = setOf(SearchSort.RELEVANCE)) {
            ProviderPage(listOf(RemotePaper("arxiv", "2401.1v1", "Fresh preprint")))
        }
        val useCase = RefreshSavedSearch(
            repository,
            MutableProviderManager(listOf(relevanceOnly)),
            Clock.fixed(Instant.parse("2026-08-12T10:00:00Z"), ZoneOffset.UTC),
        )

        useCase.await(SEARCH_ID)

        assertEquals(SearchSort.RELEVANCE, relevanceOnly.query?.sort)
        assertTrue(repository.failures.none { it.providerId == "arxiv" })
    }

    @Test
    fun `refresh waits for the stored retry deadline even when the checkpoint is ahead`() = runTest {
        val deadline = Instant.parse("2026-08-12T10:00:30Z")
        val source = SavedSearchSource(
            "arxiv",
            lastCheckedAt = deadline.plusSeconds(60),
            failure = SavedSearchFailure(SavedSearchFailureKind.RATE_LIMITED, deadline),
        )
        val repository = FakeSavedSearchRepository(feed(sources = listOf(source)))
        val provider = RecordingProvider("arxiv") { ProviderPage(emptyList()) }
        val providers = MutableProviderManager(listOf(provider))
        val early = RefreshSavedSearch(repository, providers, Clock.fixed(deadline.minusMillis(1), ZoneOffset.UTC))
        early.await(SEARCH_ID)
        assertEquals(null, provider.query)
        assertTrue(repository.failures.none { it.providerId == "arxiv" })
        assertTrue(repository.successes.isEmpty())

        RefreshSavedSearch(repository, providers, Clock.fixed(deadline, ZoneOffset.UTC)).await(SEARCH_ID)
        assertEquals("graph learning", provider.query?.text)
        assertEquals(1, repository.successes.size)
    }

    @Test
    fun `a fresh refresh respects another search's persisted provider deadline`() = runTest {
        val deadline = Instant.parse("2026-08-12T12:00:00Z")
        val repository = FakeSavedSearchRepository(
            feed(sources = listOf(SavedSearchSource("arxiv"))),
            retryDeadlines = mapOf("arxiv" to deadline),
        )
        val provider = RecordingProvider("arxiv") { ProviderPage(emptyList()) }
        val providers = MutableProviderManager(listOf(provider))
        val early = RefreshSavedSearch(repository, providers, Clock.fixed(deadline.minusSeconds(1), ZoneOffset.UTC))
        val result = RefreshAllSavedSearches(repository, early).await()
        assertEquals(null, provider.query)
        assertEquals(0, result.failedProviders)
        assertFalse(result.allAttemptsTransientlyFailed)
        assertTrue(repository.failures.none { it.providerId == "arxiv" })
        assertTrue(repository.successes.isEmpty())

        RefreshSavedSearch(repository, providers, Clock.fixed(deadline, ZoneOffset.UTC)).await(SEARCH_ID)
        assertEquals("graph learning", provider.query?.text)
    }

    @Test
    fun `refresh cancellation is never persisted as a provider failure`() = runTest {
        val repository = FakeSavedSearchRepository(
            feed().copy(search = feed().search.copy(sources = listOf(SavedSearchSource("arxiv")))),
        )
        val provider = RecordingProvider("arxiv") { throw CancellationException("stop") }
        val useCase = RefreshSavedSearch(repository, MutableProviderManager(listOf(provider)))

        var cancelled = false
        try {
            useCase.await(SEARCH_ID)
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
        assertEquals(emptyList<FailureRecord>(), repository.failures)
    }

    @Test
    fun `refresh attempts receive monotonic checkpoints when the wall clock is unchanged`() = runTest {
        val repository = FakeSavedSearchRepository(
            feed().copy(search = feed().search.copy(sources = listOf(SavedSearchSource("arxiv")))),
        )
        val provider = RecordingProvider("arxiv") { ProviderPage(emptyList()) }
        val now = Instant.parse("2026-08-12T10:00:00Z")
        val useCase = RefreshSavedSearch(
            repository,
            MutableProviderManager(listOf(provider)),
            Clock.fixed(now, ZoneOffset.UTC),
        )

        useCase.await(SEARCH_ID)
        useCase.await(SEARCH_ID)

        assertEquals(listOf(now, now.plusMillis(1)), repository.successes.map(SuccessRecord::checkedAt))
    }

    @Test
    fun `refresh checkpoint remains monotonic after restart with a backward wall clock`() = runTest {
        val persisted = Instant.parse("2026-08-12T11:00:00Z")
        val repository = FakeSavedSearchRepository(
            feed().copy(
                search = feed().search.copy(
                    sources = listOf(SavedSearchSource("arxiv", lastCheckedAt = persisted)),
                ),
            ),
        )
        val provider = RecordingProvider("arxiv") { ProviderPage(emptyList()) }
        val useCase = RefreshSavedSearch(
            repository,
            MutableProviderManager(listOf(provider)),
            Clock.fixed(persisted.minusSeconds(3_600), ZoneOffset.UTC),
        )

        useCase.await(SEARCH_ID)

        assertEquals(persisted.plusMillis(1), repository.successes.single().checkedAt)
    }

    @Test
    fun `refresh records unavailable and invalid provider outcomes without aborting siblings`() = runTest {
        val invalid = RecordingProvider("invalid") { ProviderPage(emptyList()) }
        val exploding = RecordingProvider("exploding") { error("provider crashed") }
        val repository = FakeSavedSearchRepository(
            feed().copy(
                search = feed().search.copy(
                    sources = listOf(
                        SavedSearchSource("missing"),
                        SavedSearchSource("invalid"),
                        SavedSearchSource("exploding"),
                    ),
                ),
            ),
        )
        repository.invalidRecordSuccess = true
        val result = RefreshSavedSearch(
            repository,
            MutableProviderManager(listOf(invalid, exploding)),
            Clock.fixed(Instant.EPOCH, ZoneOffset.UTC),
        ).await(SEARCH_ID)

        assertEquals(RefreshSavedSearchResult.Completed(0, 3, 0), result)
        assertEquals(
            setOf("missing", "invalid", "exploding"),
            repository.failures.map(FailureRecord::providerId).toSet(),
        )
        assertTrue(repository.failures.all { it.failure.kind == SavedSearchFailureKind.UNAVAILABLE ||
            it.failure.kind == SavedSearchFailureKind.INVALID_RESPONSE })
    }

    @Test
    fun `refresh returns not found and save hit keeps durable work when link fails`() = runTest {
        val emptyRepository = FakeSavedSearchRepository()
        assertEquals(
            RefreshSavedSearchResult.NotFound,
            RefreshSavedSearch(emptyRepository, MutableProviderManager(emptyList())).await(SEARCH_ID),
        )

        val paper = RemotePaper("arxiv", "2401.1v1", "Paper")
        val hit = SavedSearchHit(
            id = SavedSearchHitId("hit-1"),
            searchId = SEARCH_ID,
            paper = paper,
            fingerprint = "a".repeat(64),
            firstSeenAt = Instant.EPOCH,
            lastSeenAt = Instant.EPOCH,
            unread = true,
        )
        val repository = FakeSavedSearchRepository(feed(), hit)
        repository.failLink = true
        val library = FakeLibraryRepository()
        assertEquals(
            SaveSavedSearchHitResult.Saved(WorkId("w-saved")),
            SaveSavedSearchHit(repository, library).await(hit.id),
        )
        assertEquals(listOf(paper), library.saved)
        assertFalse(repository.linked)
        assertEquals(SaveSavedSearchHitResult.NotFound,
            SaveSavedSearchHit(repository, library).await(SavedSearchHitId("missing")))
    }

    @Test
    fun `background refresh shares rate limits and retries only a complete temporary outage`() = runTest {
        val first = feed(sources = listOf(SavedSearchSource("arxiv")))
        val second = feed(SavedSearchId("second"), "another query", listOf(SavedSearchSource("arxiv")))
        val repository = FakeSavedSearchRepository(initialFeeds = listOf(first, second))
        val now = Instant.parse("2026-08-12T10:00:00Z")
        suspend fun refresh(error: ProviderException): RefreshAllSavedSearchesResult {
            val provider = RecordingProvider("arxiv") { throw error }
            val single = RefreshSavedSearch(
                repository,
                MutableProviderManager(listOf(provider)),
                Clock.fixed(now, ZoneOffset.UTC),
            )
            return RefreshAllSavedSearches(repository, single).await()
        }

        val limited = refresh(ProviderException.RateLimited(7_200_000))
        assertTrue(limited.allAttemptsTransientlyFailed)
        assertEquals(1, limited.failedProviders)
        assertEquals(now.plusSeconds(7200), repository.failures.single().failure.retryAfter)
        assertTrue(refresh(ProviderException.Unavailable()).allAttemptsTransientlyFailed)
        assertFalse(refresh(ProviderException.InvalidResponse()).allAttemptsTransientlyFailed)
    }

    @Test
    fun `manual rate limit applies before the next background query on the same provider`() = runTest {
        val first = feed(sources = listOf(SavedSearchSource("slow")))
        val manual = feed(SavedSearchId("manual"), "manual query", listOf(SavedSearchSource("arxiv")))
        val last = feed(SavedSearchId("last"), "last query", listOf(SavedSearchSource("arxiv")))
        val repository = FakeSavedSearchRepository(
            initialFeeds = listOf(first, last),
            availableFeeds = listOf(first, manual, last).associateBy { it.search.id },
        )
        val started = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        val slow = RecordingProvider("slow") {
            started.complete(Unit)
            resume.await()
            ProviderPage(emptyList())
        }
        var requests = 0
        val limited = RecordingProvider("arxiv") {
            requests++
            throw ProviderException.RateLimited(7_200_000)
        }
        val single = RefreshSavedSearch(repository, MutableProviderManager(listOf(slow, limited)))
        val background = async { RefreshAllSavedSearches(repository, single).await() }
        started.await()
        single.await(manual.search.id)
        resume.complete(Unit)
        val summary = background.await()

        assertEquals(1, requests)
        assertEquals(1, summary.succeededProviders)
        assertEquals(0, summary.failedProviders)
        assertFalse(summary.allAttemptsTransientlyFailed)
    }

    @Test
    fun `background refresh checks saved searches sequentially and aggregates only completed work`() = runTest {
        val first = feed(
            id = SEARCH_ID,
            queryText = "graph learning",
            sources = listOf(SavedSearchSource("arxiv")),
        )
        val second = feed(
            id = SavedSearchId("saved-search-2"),
            queryText = "open peer review",
            sources = listOf(SavedSearchSource("semanticscholar")),
        )
        val deletedBeforeRefresh = feed(SavedSearchId("saved-search-3"), "deleted query")
        val repository = FakeSavedSearchRepository(
            initialFeeds = listOf(first, second, deletedBeforeRefresh),
            availableFeeds = mapOf(first.search.id to first, second.search.id to second),
        )
        val providerOrder = mutableListOf<String>()
        val providers = MutableProviderManager(
            listOf(
                RecordingProvider("arxiv") {
                    providerOrder += "arxiv"
                    ProviderPage(emptyList())
                },
                RecordingProvider("semanticscholar") {
                    providerOrder += "semanticscholar"
                    throw ProviderException.Unavailable()
                },
            ),
        )
        val singleRefresh = RefreshSavedSearch(repository, providers)

        val result = RefreshAllSavedSearches(repository, singleRefresh).await()

        assertEquals(RefreshAllSavedSearchesResult(2, 1, 1, 2), result)
        assertEquals(listOf("arxiv", "semanticscholar"), providerOrder)
    }

    private fun feed(
        id: SavedSearchId = SEARCH_ID,
        queryText: String = "graph learning",
        sources: List<SavedSearchSource> = listOf(SavedSearchSource("arxiv"), SavedSearchSource("semanticscholar")),
    ) = SavedSearchFeed(
        search = SavedSearch(
            id = id,
            queryText = queryText,
            sources = sources,
            createdAt = Instant.EPOCH,
        ),
        hits = emptyList(),
    )

    private class RecordingProvider(
        id: String,
        supportedSorts: Set<SearchSort> = SearchSort.entries.toSet(),
        private val result: suspend () -> ProviderPage,
    ) : PaperProvider {
        override val descriptor = ProviderDescriptor(id, id, 0, supportedSorts = supportedSorts)
        var query: PaperSearchQuery? = null

        override suspend fun search(query: PaperSearchQuery): ProviderPage {
            this.query = query
            return result()
        }

        override suspend fun get(recordId: String): RemotePaper? = null
    }

    private class FakeSavedSearchRepository(
        feed: SavedSearchFeed? = null,
        private val hit: SavedSearchHit? = null,
        initialFeeds: List<SavedSearchFeed> = listOfNotNull(feed),
        private val retryDeadlines: Map<String, Instant> = emptyMap(),
        private val availableFeeds: Map<SavedSearchId, SavedSearchFeed> = initialFeeds.associateBy { it.search.id },
    ) : SavedSearchRepository {
        override val feeds: Flow<List<SavedSearchFeed>> get() = error("Refresh must not load hits")
        private val searchIds = initialFeeds.map { it.search.id }
        val failures = mutableListOf<FailureRecord>()
        val successes = mutableListOf<SuccessRecord>()
        var invalidRecordSuccess = false
        var failLink = false
        var linked = false

        override suspend fun getRetryDeadlines() = retryDeadlines
        override suspend fun getSearchIds() = searchIds
        override suspend fun getSearch(id: SavedSearchId) = availableFeeds[id]?.search
        override suspend fun getHit(id: SavedSearchHitId): SavedSearchHit? = hit?.takeIf { it.id == id }
        override suspend fun create(queryText: String, providerIds: Set<String>) =
            CreateSavedSearchResult.Created(SEARCH_ID)

        override suspend fun delete(id: SavedSearchId) = DeleteSavedSearchResult.Deleted
        override suspend fun recordSuccess(
            id: SavedSearchId,
            providerId: String,
            records: List<RemotePaper>,
            checkedAt: Instant,
        ): Int {
            if (invalidRecordSuccess) throw IllegalArgumentException("invalid provider response")
            successes += SuccessRecord(providerId, checkedAt)
            return 2
        }

        override suspend fun recordFailure(
            id: SavedSearchId,
            providerId: String,
            failure: SavedSearchFailure,
            checkedAt: Instant,
        ) {
            failures += FailureRecord(providerId, failure, checkedAt)
        }

        override suspend fun markHitRead(id: SavedSearchHitId) = true
        override suspend fun linkHit(id: SavedSearchHitId, workId: WorkId): Boolean {
            if (failLink) error("link failed")
            linked = true
            return true
        }
    }

    private data class FailureRecord(
        val providerId: String,
        val failure: SavedSearchFailure,
        val checkedAt: Instant,
    )

    private data class SuccessRecord(
        val providerId: String,
        val checkedAt: Instant,
    )

    private class FakeLibraryRepository : LibraryRepository {
        override val library: Flow<List<LibraryPaper>> = MutableStateFlow(emptyList())
        override val collections: Flow<List<PaperCollection>> = MutableStateFlow(emptyList())
        val saved = mutableListOf<RemotePaper>()

        override suspend fun save(remote: RemotePaper): WorkId {
            saved += remote
            return WorkId("w-saved")
        }

        override suspend fun get(workId: WorkId): LibraryPaper? = null
        override suspend fun updateReadingState(state: ReadingState) = Unit
        override suspend fun remove(workId: WorkId): RemovePaperResult = RemovePaperResult.NotFound
        override suspend fun createCollection(name: String): CreateCollectionResult = CreateCollectionResult.InvalidName
        override suspend fun renameCollection(id: CollectionId, name: String): RenameCollectionResult = RenameCollectionResult.NotFound
        override suspend fun deleteCollection(id: CollectionId): DeleteCollectionResult = DeleteCollectionResult.NotFound
        override suspend fun setPaperCollections(workId: WorkId, collectionIds: Set<CollectionId>): SetPaperCollectionsResult =
            SetPaperCollectionsResult.PaperNotFound
    }

    private companion object {
        val SEARCH_ID = SavedSearchId("saved-search-1")
    }
}
