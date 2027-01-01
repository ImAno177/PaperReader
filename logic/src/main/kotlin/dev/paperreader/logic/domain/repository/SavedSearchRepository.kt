package dev.paperreader.logic.domain.repository

import dev.paperreader.logic.domain.SavedSearch
import dev.paperreader.logic.domain.SavedSearchFeed
import dev.paperreader.logic.domain.SavedSearchFailure
import dev.paperreader.logic.domain.SavedSearchHit
import dev.paperreader.logic.domain.SavedSearchHitId
import dev.paperreader.logic.domain.SavedSearchId
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.provider.RemotePaper
import java.time.Instant
import kotlinx.coroutines.flow.Flow

sealed interface CreateSavedSearchResult {
    data class Created(val searchId: SavedSearchId) : CreateSavedSearchResult
    data class AlreadyExists(val searchId: SavedSearchId) : CreateSavedSearchResult
    data object InvalidQuery : CreateSavedSearchResult
    data object NoProviders : CreateSavedSearchResult
}

sealed interface DeleteSavedSearchResult {
    data object Deleted : DeleteSavedSearchResult
    data object NotFound : DeleteSavedSearchResult
}

interface SavedSearchRepository {
    val feeds: Flow<List<SavedSearchFeed>>

    suspend fun getRetryDeadlines(): Map<String, Instant>

    suspend fun getSearchIds(): List<SavedSearchId>

    suspend fun getSearch(id: SavedSearchId): SavedSearch?

    suspend fun getHit(id: SavedSearchHitId): SavedSearchHit?

    suspend fun create(
        queryText: String,
        providerIds: Set<String>,
    ): CreateSavedSearchResult

    suspend fun delete(id: SavedSearchId): DeleteSavedSearchResult

    suspend fun recordSuccess(
        search: SavedSearch,
        providerId: String,
        records: List<RemotePaper>,
        checkedAt: Instant,
    ): Int

    suspend fun recordFailure(
        search: SavedSearch,
        providerId: String,
        failure: SavedSearchFailure,
        checkedAt: Instant,
    )

    suspend fun markHitRead(id: SavedSearchHitId): Boolean

    suspend fun linkHit(id: SavedSearchHitId, workId: WorkId): Boolean
}
