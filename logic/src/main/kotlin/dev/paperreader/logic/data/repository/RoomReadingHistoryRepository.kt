package dev.paperreader.logic.data.repository

import androidx.room.withTransaction
import dev.paperreader.logic.data.LibraryDatabase
import dev.paperreader.logic.data.ReadingHistoryRow
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.domain.history.ReadingDay
import dev.paperreader.logic.domain.history.ReadingHistoryEntry
import dev.paperreader.logic.domain.history.ReadingHistoryRepository
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal class RoomReadingHistoryRepository(
    private val database: LibraryDatabase,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : ReadingHistoryRepository {
    private val dao = database.readingHistoryDao()
    private val dayDao = database.readingDayDao()

    override val history: Flow<List<ReadingHistoryEntry>> = dao.observeHistory()
        .map { rows -> rows.map(ReadingHistoryRow::toDomain) }
        .distinctUntilChanged()

    override fun readingDays(since: LocalDate): Flow<List<ReadingDay>> = dayDao.observeDays(since.toEpochDay())
        .map { rows -> rows.map { ReadingDay(LocalDate.ofEpochDay(it.epochDay), Duration.ofMillis(it.durationMillis)) } }
        .distinctUntilChanged()

    override suspend fun record(workId: WorkId, readAt: Instant, duration: Duration) {
        require(!duration.isNegative) { "Reading duration cannot be negative" }
        database.withTransaction {
            dao.record(workId.value, readAt.toEpochMilli(), duration.toMillis())
            if (!duration.isZero) {
                dayDao.addDuration(readAt.atZone(zone()).toLocalDate().toEpochDay(), duration.toMillis())
            }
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
