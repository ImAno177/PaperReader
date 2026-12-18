package dev.paperreader.app.ui.model

import dev.paperreader.logic.domain.LibraryStats
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Test

class StatsPresentationTest {
    @Test
    fun snapshotCarriesEveryLibraryFigureUnchanged() {
        val snapshot = buildStatsSnapshot(
            LibraryStats(
                paperCount = 4,
                readingCount = 1,
                finishedCount = 1,
                unreadCount = 2,
                localDocumentCount = 1,
                annotationCount = 4,
                collectionCount = 2,
                historyEntryCount = 2,
                totalReadDuration = Duration.ofMillis(135_000),
                pendingTaskCount = 2,
                savedSearchCount = 2,
            ),
        )

        assertEquals(
            PaperStatsSnapshot(
                libraryCount = 4,
                readingCount = 1,
                finishedCount = 1,
                unreadCount = 2,
                localDocumentCount = 1,
                annotationCount = 4,
                collectionCount = 2,
                historyEntryCount = 2,
                totalReadDuration = Duration.ofMillis(135_000),
                pendingTaskCount = 2,
                savedSearchCount = 2,
            ),
            snapshot,
        )
        assertEquals(2L, snapshot.totalReadDuration.toMinutes())
    }

    @Test
    fun emptyLibraryProducesZeroFigures() {
        val snapshot = buildStatsSnapshot(
            LibraryStats(0, 0, 0, 0, 0, 0, 0, 0, Duration.ZERO, 0, 0),
        )

        assertEquals(0, snapshot.libraryCount)
        assertEquals(0, snapshot.unreadCount)
        assertEquals(Duration.ZERO, snapshot.totalReadDuration)
        assertEquals(0, snapshot.savedSearchCount)
    }
}
