package dev.paperreader.logic.data.repository

import androidx.room.withTransaction
import dev.paperreader.logic.data.LibraryDatabase
import dev.paperreader.logic.data.ReadingHistoryRow
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.domain.history.ReadingDay
import dev.paperreader.logic.domain.history.ReadingHistoryEntry
import dev.paperreader.logic.domain.history.ReadingHistoryRepository
import dev.paperreader.logic.domain.history.ReadingInterval
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal class RoomReadingHistoryRepository(
    private val database: LibraryDatabase,
) : ReadingHistoryRepository {
    private val dao = database.readingHistoryDao()
    private val dayDao = database.readingDayDao()

    override val history: Flow<List<ReadingHistoryEntry>> = dao.observeHistory()
        .map { rows -> rows.map(ReadingHistoryRow::toDomain) }
        .distinctUntilChanged()

    override fun readingDays(since: LocalDate): Flow<List<ReadingDay>> = dayDao.observeDays(since.toEpochDay())
        .map { rows -> rows.map { ReadingDay(LocalDate.ofEpochDay(it.epochDay), Duration.ofMillis(it.durationMillis)) } }
        .distinctUntilChanged()

    override suspend fun record(workId: WorkId, intervals: List<ReadingInterval>) {
        val readAt = intervals.last().endedAt.toInstant().toEpochMilli()
        database.withTransaction {
            dao.record(workId.value, readAt, intervals.sumOf { it.durationMillis })
            intervals.forEach { addReadingDays(it) }
        }
    }

    private suspend fun addReadingDays(interval: ReadingInterval) {
        val zone = interval.endedAt.zone
        val end = interval.endedAt.toInstant().toEpochMilli()
        var start = end - interval.durationMillis
        while (start < end) {
            val day = Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
            val nextDay = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val until = minOf(nextDay, end)
            dayDao.addDuration(day.toEpochDay(), until - start)
            start = until
        }
    }

    override suspend fun remove(workId: WorkId) = dao.remove(workId.value)
}

private fun ReadingHistoryRow.toDomain() = ReadingHistoryEntry(
    workId = WorkId(workId),
    title = title,
    lastReadAt = Instant.ofEpochMilli(lastReadAtEpochMillis),
    totalReadDuration = Duration.ofMillis(totalReadDurationMillis),
    sessionCount = sessionCount,
    progression = progression,
)
