package dev.paperreader.logic.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

data class SavedSearchHitSnapshot(
    val id: String,
    val providerRecordId: String,
    val fingerprint: String,
    val linkedWorkId: String?,
    val firstSeenAtEpochMillis: Long,
    val unread: Boolean,
)

@Dao
interface SavedSearchDao {
    @Query("SELECT * FROM saved_searches ORDER BY createdAtEpochMillis, id")
    suspend fun getAllSearches(): List<SavedSearchEntity>

    @Query("SELECT * FROM saved_search_sources ORDER BY searchId, providerId")
    suspend fun getAllSources(): List<SavedSearchSourceEntity>

    @Query("SELECT * FROM saved_search_sources WHERE retryAfterEpochMillis IS NOT NULL")
    suspend fun getRateLimitedSources(): List<SavedSearchSourceEntity>

    @Query("SELECT * FROM saved_search_hits ORDER BY searchId, providerId, providerRecordId")
    suspend fun getAllHits(): List<SavedSearchHitEntity>

    @Transaction
    @Query("SELECT * FROM saved_searches ORDER BY createdAtEpochMillis DESC, id")
    fun observeFeeds(): Flow<List<SavedSearchAggregate>>

    @Transaction
    @Query("SELECT * FROM saved_searches WHERE id IN (:ids)")
    suspend fun getFeedsByIds(ids: List<String>): List<SavedSearchAggregate>

    @Query("SELECT id FROM saved_searches ORDER BY createdAtEpochMillis DESC, id")
    suspend fun getSearchIds(): List<String>

    @Transaction
    @Query("SELECT * FROM saved_searches WHERE id = :id LIMIT 1")
    suspend fun getSearch(id: String): SavedSearchWithSources?

    @Query(
        """
        SELECT source.* FROM saved_search_sources AS source
        JOIN saved_searches AS search ON search.id = source.searchId
        WHERE source.searchId = :searchId AND source.providerId = :providerId
          AND search.createdAtEpochMillis = :createdAt
        """,
    )
    suspend fun getSource(searchId: String, providerId: String, createdAt: Long): SavedSearchSourceEntity?

    @Query("SELECT * FROM saved_search_hits WHERE id = :id LIMIT 1")
    suspend fun getHit(id: String): SavedSearchHitEntity?

    @Query("SELECT * FROM saved_search_hits WHERE id IN (:ids)")
    suspend fun getHitsByIds(ids: List<String>): List<SavedSearchHitEntity>

    @Query(
        """
        SELECT id, providerRecordId, fingerprint, linkedWorkId, firstSeenAtEpochMillis, unread
        FROM saved_search_hits
        WHERE searchId = :searchId AND providerId = :providerId AND providerRecordId IN (:recordIds)
        """,
    )
    suspend fun getHitSnapshots(
        searchId: String,
        providerId: String,
        recordIds: List<String>,
    ): List<SavedSearchHitSnapshot>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSearch(search: SavedSearchEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSources(sources: List<SavedSearchSourceEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHits(hits: List<SavedSearchHitEntity>)

    @Query("DELETE FROM saved_searches WHERE id = :id")
    suspend fun deleteSearch(id: String): Int

    @Query("UPDATE saved_search_hits SET unread = 0 WHERE id = :id")
    suspend fun markHitRead(id: String): Int

    @Query("UPDATE saved_search_hits SET linkedWorkId = :workId WHERE id = :id")
    suspend fun linkHit(id: String, workId: String): Int

    @Query(
        """
        DELETE FROM saved_search_hits
        WHERE id IN (
            SELECT id FROM saved_search_hits
            WHERE searchId = :searchId AND providerId = :providerId
            ORDER BY COALESCE(providerUpdatedAtEpochMillis, firstSeenAtEpochMillis) DESC,
                     firstSeenAtEpochMillis DESC,
                     id
            LIMIT -1 OFFSET :keep
        )
        """,
    )
    suspend fun pruneHits(searchId: String, providerId: String, keep: Int): Int
}

