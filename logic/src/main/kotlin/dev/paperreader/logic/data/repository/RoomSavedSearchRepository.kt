package dev.paperreader.logic.data.repository

import androidx.room.withTransaction
import dev.paperreader.logic.data.LibraryDatabase
import dev.paperreader.logic.data.SavedSearchAggregate
import dev.paperreader.logic.data.SavedSearchEntity
import dev.paperreader.logic.data.SavedSearchHitEntity
import dev.paperreader.logic.data.SavedSearchRecordCodec
import dev.paperreader.logic.data.SavedSearchSourceEntity
import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.PaperIdentifier
import dev.paperreader.logic.domain.SavedSearch
import dev.paperreader.logic.domain.SavedSearchFailure
import dev.paperreader.logic.domain.SavedSearchFailureKind
import dev.paperreader.logic.domain.SavedSearchFeed
import dev.paperreader.logic.domain.SavedSearchHit
import dev.paperreader.logic.domain.SavedSearchHitId
import dev.paperreader.logic.domain.SavedSearchId
import dev.paperreader.logic.domain.SavedSearchSource
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.domain.identity.IdentifierNormalizer
import dev.paperreader.logic.domain.normalizeSavedSearchQuery
import dev.paperreader.logic.domain.repository.CreateSavedSearchResult
import dev.paperreader.logic.domain.repository.DeleteSavedSearchResult
import dev.paperreader.logic.domain.repository.SavedSearchRepository
import dev.paperreader.logic.provider.RemotePaper
import java.security.MessageDigest
import java.time.Clock
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.flow

internal class RoomSavedSearchRepository(
    private val database: LibraryDatabase,
    private val clock: Clock = Clock.systemUTC(),
) : SavedSearchRepository {
    private val dao = database.savedSearchDao()
    private val libraryDao = database.libraryDao()

    override val feeds: Flow<List<SavedSearchFeed>> = flow {
        var previous = emptyMap<String, FeedSnapshot>()
        dao.observeFeeds().collect { rows ->
            val next = mutableMapOf<String, FeedSnapshot>()
            var remaining = MAX_CACHED_PAYLOAD_CHARS
            val feeds = rows.map { row ->
                val id = row.search.id
                val old = previous[id]
                val snapshot = if (old != null && old.row == row) old else FeedSnapshot(row, old)
                if (next.size < MAX_CACHED_FEEDS && snapshot.payloadChars <= remaining) {
                    next[id] = snapshot
                    remaining -= snapshot.payloadChars
                }
                snapshot.feed
            }
            previous = next
            emit(feeds)
        }
    }.flowOn(Dispatchers.Default).distinctUntilChanged()

    override suspend fun getRetryDeadlines(): Map<String, Instant> = dao.getRateLimitedSources()
        .groupBy(SavedSearchSourceEntity::providerId)
        .mapValues { (_, rows) -> Instant.ofEpochMilli(rows.maxOf { checkNotNull(it.retryAfterEpochMillis) }) }

    override suspend fun getSearchIds(): List<SavedSearchId> = dao.getSearchIds().map(::SavedSearchId)

    override suspend fun getSearch(id: SavedSearchId): SavedSearch? =
        dao.getSearch(id.value)?.let { it.search.toDomain(it.sources) }

    override suspend fun getHit(id: SavedSearchHitId): SavedSearchHit? = dao.getHit(id.value)?.toDomain()

    override suspend fun create(
        queryText: String,
        providerIds: Set<String>,
    ): CreateSavedSearchResult {
        val normalizedQuery = normalizeSavedSearchQuery(queryText) ?: return CreateSavedSearchResult.InvalidQuery
        val normalizedProviders = providerIds
            .map { it.trim().lowercase() }
            .filter { it.matches(PROVIDER_ID_PATTERN) }
            .distinct()
            .sorted()
        if (normalizedProviders.isEmpty()) return CreateSavedSearchResult.NoProviders
        return database.withTransaction {
            val id = stableSavedSearchId(normalizedQuery, normalizedProviders)
            val now = clock.instant().toEpochMilli()
            if (dao.insertSearch(SavedSearchEntity(id.value, normalizedQuery, now)) == -1L) {
                return@withTransaction CreateSavedSearchResult.AlreadyExists(id)
            }
            dao.upsertSources(
                normalizedProviders.map { providerId ->
                    SavedSearchSourceEntity(
                        searchId = id.value,
                        providerId = providerId,
                        lastCheckedAtEpochMillis = null,
                        lastSuccessAtEpochMillis = null,
                        failureKind = null,
                        retryAfterEpochMillis = null,
                    )
                },
            )
            CreateSavedSearchResult.Created(id)
        }
    }

    override suspend fun delete(id: SavedSearchId): DeleteSavedSearchResult = database.withTransaction {
        if (dao.deleteSearch(id.value) == 1) {
            DeleteSavedSearchResult.Deleted
        } else {
            DeleteSavedSearchResult.NotFound
        }
    }

    override suspend fun recordSuccess(
        id: SavedSearchId,
        providerId: String,
        records: List<RemotePaper>,
        checkedAt: Instant,
    ): Int {
        val normalizedProviderId = providerId.trim().lowercase()
        require(records.all { it.providerId.lowercase() == normalizedProviderId }) {
            "Saved-search results must belong to the refreshed provider"
        }
        return database.withTransaction {
            val source = checkNotNull(dao.getSource(id.value, normalizedProviderId)) {
                "Saved-search source no longer exists"
            }
            if (source.lastCheckedAtEpochMillis?.let { it >= checkedAt.toEpochMilli() } == true) {
                return@withTransaction 0
            }
            val prepared = records.distinctBy(RemotePaper::providerRecordId).map { record ->
                val payload = SavedSearchRecordCodec.encode(record)
                PreparedRecord(record, payload, SavedSearchRecordCodec.fingerprint(payload), exactAliases(record))
            }
            val existingHits = prepared.map { it.record.providerRecordId }
                .chunked(LOOKUP_BATCH_SIZE)
                .flatMap { dao.getHitSnapshots(id.value, normalizedProviderId, it) }
                .associateBy { it.providerRecordId }
            val workIds = lookupWorkIds(prepared)
            val establishesBaseline = source.lastSuccessAtEpochMillis == null
            val rechecked = prepared.mapNotNull { incoming ->
                val existing = existingHits[incoming.record.providerRecordId] ?: return@mapNotNull null
                if (!establishesBaseline && !existing.unread && incoming.record.citationMetrics != null &&
                    existing.fingerprint != incoming.fingerprint
                ) {
                    existing.id
                } else {
                    null
                }
            }.chunked(LOOKUP_BATCH_SIZE).flatMap { dao.getHitsByIds(it) }.associateBy { it.id }
            var newlyUnread = 0
            val rows = prepared.map { incoming ->
                val record = incoming.record
                val existing = existingHits[record.providerRecordId]
                val matchedWorkId = incoming.aliases.flatMap { workIds[it].orEmpty() }.distinct().singleOrNull()
                val unread = when {
                    establishesBaseline -> existing?.unread ?: false
                    existing == null -> true
                    existing.unread -> true
                    existing.fingerprint == incoming.fingerprint -> false
                    else -> rechecked[existing.id]?.let { previous ->
                        SavedSearchRecordCodec.onlyCitationCheckTimeChanged(previous, record)
                    } != true
                }
                if (unread && existing?.unread != true) newlyUnread += 1
                SavedSearchHitEntity(
                    id = existing?.id ?: stableHitId(id, normalizedProviderId, record.providerRecordId),
                    searchId = id.value,
                    providerId = normalizedProviderId,
                    providerRecordId = record.providerRecordId,
                    fingerprint = incoming.fingerprint,
                    recordPayload = incoming.payload,
                    linkedWorkId = matchedWorkId ?: existing?.linkedWorkId,
                    providerUpdatedAtEpochMillis = record.updatedAt?.toEpochMilli(),
                    firstSeenAtEpochMillis = existing?.firstSeenAtEpochMillis ?: checkedAt.toEpochMilli(),
                    lastSeenAtEpochMillis = checkedAt.toEpochMilli(),
                    unread = unread,
                )
            }
            if (rows.isNotEmpty()) dao.upsertHits(rows)
            dao.pruneHits(id.value, normalizedProviderId, MAX_HITS_PER_SOURCE)
            dao.upsertSources(
                listOf(
                    source.copy(
                        lastCheckedAtEpochMillis = checkedAt.toEpochMilli(),
                        lastSuccessAtEpochMillis = checkedAt.toEpochMilli(),
                        failureKind = null,
                        retryAfterEpochMillis = null,
                    ),
                ),
            )
            newlyUnread
        }
    }

    override suspend fun recordFailure(
        id: SavedSearchId,
        providerId: String,
        failure: SavedSearchFailure,
        checkedAt: Instant,
    ) {
        database.withTransaction {
            val source = dao.getSource(id.value, providerId.lowercase()) ?: return@withTransaction
            if (source.lastCheckedAtEpochMillis?.let { it >= checkedAt.toEpochMilli() } == true) {
                return@withTransaction
            }
            dao.upsertSources(
                listOf(
                    source.copy(
                        lastCheckedAtEpochMillis = checkedAt.toEpochMilli(),
                        failureKind = failure.kind.name,
                        retryAfterEpochMillis = failure.retryAfter?.toEpochMilli(),
                    ),
                ),
            )
        }
    }

    override suspend fun markHitRead(id: SavedSearchHitId): Boolean = dao.markHitRead(id.value) == 1

    override suspend fun linkHit(id: SavedSearchHitId, workId: WorkId): Boolean =
        dao.linkHit(id.value, workId.value) == 1

    private fun exactAliases(record: RemotePaper): List<AliasKey> {
        val providerIdentifier = PaperIdentifier(IdentifierType.PROVIDER, record.providerRecordId, record.providerId)
        return (record.identifiers + providerIdentifier).mapNotNull { identifier ->
            runCatching { IdentifierNormalizer.canonical(identifier) }.getOrNull()?.toAliasKey()
        }
    }

    private suspend fun lookupWorkIds(records: List<PreparedRecord>): Map<AliasKey, Set<String>> {
        val groups = records.flatMap { it.aliases }.distinct().groupBy { it.type to it.authority }
        val workIds = mutableMapOf<AliasKey, MutableSet<String>>()
        for ((scope, aliases) in groups) {
            val (type, authority) = scope
            for (values in aliases.map { it.value }.chunked(LOOKUP_BATCH_SIZE)) {
                for (row in libraryDao.findIdentifiers(type, authority, values)) {
                    workIds.getOrPut(AliasKey(type, row.value, authority)) { mutableSetOf() }.add(row.workId)
                }
            }
        }
        return workIds
    }

    private data class PreparedRecord(
        val record: RemotePaper,
        val payload: String,
        val fingerprint: String,
        val aliases: List<AliasKey>,
    )

    private companion object {
        val PROVIDER_ID_PATTERN = Regex("[a-z0-9][a-z0-9._-]*")
        const val LOOKUP_BATCH_SIZE = 900
        const val MAX_HITS_PER_SOURCE = 200
        const val MAX_CACHED_FEEDS = 128
        const val MAX_CACHED_PAYLOAD_CHARS = 2L * 1024 * 1024
    }
}

private fun SavedSearchEntity.toDomain(sources: List<SavedSearchSourceEntity>) = SavedSearch(
    id = SavedSearchId(id),
    queryText = queryText,
    sources = sources.sortedBy(SavedSearchSourceEntity::providerId).map(SavedSearchSourceEntity::toDomain),
    createdAt = Instant.ofEpochMilli(createdAtEpochMillis),
)

private class FeedSnapshot(val row: SavedSearchAggregate, previous: FeedSnapshot?) {
    val payloadChars = row.hits.sumOf { it.recordPayload.length.toLong() }
    private val hits: List<SavedSearchHit> = row.hits.mapIndexed { index, hit ->
        if (previous == null) return@mapIndexed hit.toDomain()
        val old = previous.row.hits.getOrNull(index) ?: return@mapIndexed hit.toDomain()
        when {
            old == hit -> previous.hits[index]
            old.providerId == hit.providerId && old.providerRecordId == hit.providerRecordId &&
                old.fingerprint == hit.fingerprint && old.recordPayload == hit.recordPayload ->
                hit.toDomain(previous.hits[index].paper)
            else -> hit.toDomain()
        }
    }

    val feed = SavedSearchFeed(
        search = row.search.toDomain(row.sources),
        hits = hits.sortedWith(
            compareByDescending<SavedSearchHit> { it.unread }
                .thenByDescending { it.paper.updatedAt ?: it.firstSeenAt }
                .thenByDescending(SavedSearchHit::firstSeenAt)
                .thenBy { it.id.value },
        ),
    )
}

private fun SavedSearchSourceEntity.toDomain() = SavedSearchSource(
    providerId = providerId,
    lastCheckedAt = lastCheckedAtEpochMillis?.let(Instant::ofEpochMilli),
    lastSuccessAt = lastSuccessAtEpochMillis?.let(Instant::ofEpochMilli),
    failure = failureKind?.let { kind ->
        SavedSearchFailure(
            kind = SavedSearchFailureKind.valueOf(kind),
            retryAfter = retryAfterEpochMillis?.let(Instant::ofEpochMilli),
        )
    },
)

private fun SavedSearchHitEntity.verifiedPaper(): RemotePaper {
    val paper = SavedSearchRecordCodec.decode(recordPayload)
    require(paper.providerId.lowercase() == providerId && paper.providerRecordId == providerRecordId) {
        "Saved-search snapshot identity does not match its row"
    }
    require(SavedSearchRecordCodec.fingerprint(recordPayload) == fingerprint) {
        "Saved-search snapshot fingerprint does not match its row"
    }
    return paper
}

private fun SavedSearchHitEntity.toDomain(paper: RemotePaper = verifiedPaper()): SavedSearchHit {
    return SavedSearchHit(
        id = SavedSearchHitId(id),
        searchId = SavedSearchId(searchId),
        paper = paper,
        fingerprint = fingerprint,
        linkedWorkId = linkedWorkId?.let(::WorkId),
        firstSeenAt = Instant.ofEpochMilli(firstSeenAtEpochMillis),
        lastSeenAt = Instant.ofEpochMilli(lastSeenAtEpochMillis),
        unread = unread,
    )
}

internal fun stableHitId(searchId: SavedSearchId, providerId: String, providerRecordId: String): String {
    val key = "${searchId.value}|$providerId|$providerRecordId"
    return "ssh-" + MessageDigest.getInstance("SHA-256")
        .digest(key.toByteArray(Charsets.UTF_8))
        .toHexString()
}

internal fun stableSavedSearchId(queryText: String, providerIds: List<String>): SavedSearchId {
    val key = queryText + "|" + providerIds.joinToString(",")
    return SavedSearchId(
        "ss-" + MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(Charsets.UTF_8))
            .toHexString(),
    )
}
