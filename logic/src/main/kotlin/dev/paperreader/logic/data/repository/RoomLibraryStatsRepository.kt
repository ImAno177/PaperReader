package dev.paperreader.logic.data.repository

import dev.paperreader.logic.data.LibraryDatabase
import dev.paperreader.logic.data.LibraryStatsRow
import dev.paperreader.logic.domain.LibraryStats
import dev.paperreader.logic.domain.repository.LibraryStatsRepository
import java.time.Duration
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal class RoomLibraryStatsRepository(database: LibraryDatabase) : LibraryStatsRepository {
    private val dao = database.libraryStatsDao()

    override fun observeStats(): Flow<LibraryStats> = dao.observeStats()
        .map { row -> row.toDomain() }
        .distinctUntilChanged()
}

private fun LibraryStatsRow.toDomain() = LibraryStats(
    paperCount = paperCount,
    readingCount = readingCount,
    finishedCount = finishedCount,
    unreadCount = unreadCount,
    localDocumentCount = localDocumentCount,
    annotationCount = annotationCount,
    collectionCount = collectionCount,
    historyEntryCount = historyEntryCount,
    totalReadDuration = Duration.ofMillis(totalReadDurationMillis),
    pendingTaskCount = pendingTaskCount,
    savedSearchCount = savedSearchCount,
)
