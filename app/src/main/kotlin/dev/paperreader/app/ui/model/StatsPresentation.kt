package dev.paperreader.app.ui.model

import dev.paperreader.logic.domain.LibraryStats
import java.time.Duration

data class PaperStatsSnapshot(
    val libraryCount: Int,
    val readingCount: Int,
    val finishedCount: Int,
    val unreadCount: Int,
    val localDocumentCount: Int,
    val annotationCount: Int,
    val collectionCount: Int,
    val historyEntryCount: Int,
    val totalReadDuration: Duration,
    val pendingTaskCount: Int,
    val savedSearchCount: Int,
)

fun buildStatsSnapshot(stats: LibraryStats): PaperStatsSnapshot = PaperStatsSnapshot(
    libraryCount = stats.paperCount,
    readingCount = stats.readingCount,
    finishedCount = stats.finishedCount,
    unreadCount = stats.unreadCount,
    localDocumentCount = stats.localDocumentCount,
    annotationCount = stats.annotationCount,
    collectionCount = stats.collectionCount,
    historyEntryCount = stats.historyEntryCount,
    totalReadDuration = stats.totalReadDuration,
    pendingTaskCount = stats.pendingTaskCount,
    savedSearchCount = stats.savedSearchCount,
)
