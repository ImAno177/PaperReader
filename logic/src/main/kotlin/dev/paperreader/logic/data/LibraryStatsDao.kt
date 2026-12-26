package dev.paperreader.logic.data

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class LibraryStatsRow(
    val paperCount: Int,
    val readingCount: Int,
    val finishedCount: Int,
    val unreadCount: Int,
    val localDocumentCount: Int,
    val annotationCount: Int,
    val collectionCount: Int,
    val historyEntryCount: Int,
    val totalReadDurationMillis: Long,
    val pendingTaskCount: Int,
    val savedSearchCount: Int,
)

@Dao
interface LibraryStatsDao {
    @Query(
        """
        SELECT
            paperCount,
            readingCount,
            finishedCount,
            paperCount - nonUnreadCount AS unreadCount,
            (SELECT COUNT(DISTINCT files.manifestationId) FROM files
                INNER JOIN manifestations ON manifestations.id = files.manifestationId
                INNER JOIN works ON works.id = manifestations.workId
                WHERE files.localPath IS NOT NULL
                  AND files.sha256 IS NOT NULL
                  AND files.byteLength IS NOT NULL) AS localDocumentCount,
            (SELECT COUNT(*) FROM annotations
                INNER JOIN works ON works.id = annotations.workId) AS annotationCount,
            (SELECT COUNT(*) FROM collections) AS collectionCount,
            historyEntryCount,
            totalReadDurationMillis,
            (SELECT COUNT(*) FROM paper_tasks
                WHERE state IN ('QUEUED', 'RUNNING')) AS pendingTaskCount,
            (SELECT COUNT(*) FROM saved_searches) AS savedSearchCount
        FROM (SELECT COUNT(*) AS paperCount FROM works) AS papers
        CROSS JOIN (
            SELECT
                COUNT(CASE WHEN reading_state.status = 'READING' THEN 1 END) AS readingCount,
                COUNT(CASE WHEN reading_state.status = 'FINISHED' THEN 1 END) AS finishedCount,
                COUNT(CASE WHEN reading_state.status <> 'UNREAD' THEN 1 END) AS nonUnreadCount
            FROM reading_state
            INNER JOIN works ON works.id = reading_state.workId
        ) AS states
        CROSS JOIN (
            SELECT
                COUNT(*) AS historyEntryCount,
                COALESCE(SUM(reading_history.totalReadDurationMillis), 0) AS totalReadDurationMillis
            FROM reading_history
            INNER JOIN works ON works.id = reading_history.workId
        ) AS history
        """,
    )
    fun observeStats(): Flow<LibraryStatsRow>
}
