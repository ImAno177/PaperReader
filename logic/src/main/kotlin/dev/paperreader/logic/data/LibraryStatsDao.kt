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
            (SELECT COUNT(*) FROM works) AS paperCount,
            (SELECT COUNT(*) FROM works
                INNER JOIN reading_state ON reading_state.workId = works.id
                WHERE reading_state.status = 'READING') AS readingCount,
            (SELECT COUNT(*) FROM works
                INNER JOIN reading_state ON reading_state.workId = works.id
                WHERE reading_state.status = 'FINISHED') AS finishedCount,
            (SELECT COUNT(*) FROM works
                LEFT JOIN reading_state ON reading_state.workId = works.id
                WHERE reading_state.workId IS NULL OR reading_state.status = 'UNREAD') AS unreadCount,
            (SELECT COUNT(DISTINCT files.manifestationId) FROM files
                INNER JOIN manifestations ON manifestations.id = files.manifestationId
                INNER JOIN works ON works.id = manifestations.workId
                WHERE files.localPath IS NOT NULL
                  AND files.sha256 IS NOT NULL
                  AND files.byteLength IS NOT NULL) AS localDocumentCount,
            (SELECT COUNT(*) FROM annotations
                INNER JOIN works ON works.id = annotations.workId) AS annotationCount,
            (SELECT COUNT(*) FROM collections) AS collectionCount,
            (SELECT COUNT(*) FROM reading_history
                INNER JOIN works ON works.id = reading_history.workId) AS historyEntryCount,
            (SELECT COALESCE(SUM(reading_history.totalReadDurationMillis), 0) FROM reading_history
                INNER JOIN works ON works.id = reading_history.workId) AS totalReadDurationMillis,
            (SELECT COUNT(*) FROM paper_tasks
                WHERE state IN ('QUEUED', 'RUNNING')) AS pendingTaskCount,
            (SELECT COUNT(*) FROM saved_searches) AS savedSearchCount
        """,
    )
    fun observeStats(): Flow<LibraryStatsRow>
}
