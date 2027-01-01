package dev.paperreader.logic.domain.history

import dev.paperreader.logic.domain.WorkId
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.Flow

data class ReadingHistoryEntry(
    val workId: WorkId,
    val title: String,
    val lastReadAt: Instant,
    val totalReadDuration: Duration,
    val sessionCount: Int,
    val progression: Double,
)

data class ReadingDay(
    val date: LocalDate,
    val duration: Duration,
)

data class ReadingInterval(val endedAt: ZonedDateTime, val durationMillis: Long) {
    init {
        require(durationMillis >= 0L)
    }
}

interface ReadingHistoryRepository {
    val history: Flow<List<ReadingHistoryEntry>>

    fun readingDays(since: LocalDate): Flow<List<ReadingDay>>

    suspend fun record(workId: WorkId, intervals: List<ReadingInterval>)

    suspend fun remove(workId: WorkId)
}
