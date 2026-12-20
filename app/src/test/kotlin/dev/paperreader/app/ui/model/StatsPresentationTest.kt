package dev.paperreader.app.ui.model

import dev.paperreader.logic.domain.LibraryStats
import dev.paperreader.logic.domain.history.ReadingDay
import java.time.Duration
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StatsPresentationTest {
    private val today = LocalDate.of(2026, 12, 20)

    private fun readDay(date: LocalDate, minutes: Long) = ReadingDay(date, Duration.ofMinutes(minutes))

    private fun weekOf(vararg days: ReadingDay) = buildReadingWeek(days.toList(), today)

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
            emptyList(),
            today,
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
                readingWeek = buildReadingWeek(emptyList(), today),
            ),
            snapshot,
        )
        assertEquals(2L, snapshot.totalReadDuration.toMinutes())
    }

    @Test
    fun emptyLibraryProducesZeroFigures() {
        val snapshot = buildStatsSnapshot(
            LibraryStats(0, 0, 0, 0, 0, 0, 0, 0, Duration.ZERO, 0, 0),
            emptyList(),
            today,
        )

        assertEquals(0, snapshot.libraryCount)
        assertEquals(0, snapshot.unreadCount)
        assertEquals(Duration.ZERO, snapshot.totalReadDuration)
        assertEquals(0, snapshot.savedSearchCount)
    }

    @Test
    fun weekFillsMissingDaysWithZeroAndEndsToday() {
        val week = weekOf(readDay(LocalDate.of(2026, 12, 17), 5), readDay(LocalDate.of(2026, 12, 19), 12))

        assertEquals(7, week.days.size)
        assertEquals(LocalDate.of(2026, 12, 14), week.days.first().date)
        assertEquals(today, week.days.last().date)
        assertEquals(
            listOf(0L, 0L, 0L, 5L, 0L, 12L, 0L),
            week.days.map { it.duration.toMinutes() },
        )
        assertEquals(Duration.ofMinutes(17), week.totalDuration)
    }

    @Test
    fun readingOutsideTheWeekIsNotCountedInTheWeekTotal() {
        val week = weekOf(readDay(LocalDate.of(2026, 12, 1), 30))

        assertEquals(Duration.ZERO, week.totalDuration)
        assertTrue(week.days.all { it.duration.isZero })
    }

    @Test
    fun streakHoldsWhenTodayIsEmptyButYesterdayWasRead() {
        val week = weekOf(readDay(LocalDate.of(2026, 12, 18), 10), readDay(LocalDate.of(2026, 12, 19), 10))

        assertEquals(2, week.streakDays)
    }

    @Test
    fun streakCountsTodayWhenRead() {
        val week = weekOf(readDay(LocalDate.of(2026, 12, 19), 10), readDay(today, 4))

        assertEquals(2, week.streakDays)
    }

    @Test
    fun gapBreaksTheStreak() {
        val week = weekOf(
            readDay(LocalDate.of(2026, 12, 17), 10),
            readDay(LocalDate.of(2026, 12, 19), 10),
            readDay(today, 10),
        )

        assertEquals(2, week.streakDays)
    }

    @Test
    fun streakIsZeroWhenNeitherTodayNorYesterdayWasRead() {
        assertEquals(0, weekOf(readDay(LocalDate.of(2026, 12, 17), 10)).streakDays)
    }

    @Test
    fun streakIsNotCappedAtTheWeekWindow() {
        val readDays = (0L..10L).map { readDay(today.minusDays(it), 1) }

        assertEquals(11, buildReadingWeek(readDays, today).streakDays)
    }

    @Test
    fun barsScaleToTheBusiestDayWithAVisibleMinimumForShortReads() {
        val fractions = weekOf(
            readDay(LocalDate.of(2026, 12, 18), 60),
            readDay(LocalDate.of(2026, 12, 19), 1),
        ).barFractions()

        assertEquals(0f, fractions[0])
        assertEquals(1f, fractions[4])
        assertEquals(MIN_VISIBLE_BAR_FRACTION, fractions[5])
        assertEquals(0f, fractions[6])
    }

    @Test
    fun emptyWeekHasNoBars() {
        assertTrue(weekOf().barFractions().all { it == 0f })
    }
}
