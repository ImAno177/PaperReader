package dev.paperreader.logic.domain

import java.time.Duration

data class LibraryStats(
    val paperCount: Int,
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
