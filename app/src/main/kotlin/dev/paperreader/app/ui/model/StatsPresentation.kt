package dev.paperreader.app.ui.model

import dev.paperreader.logic.domain.LibraryStats
import dev.paperreader.logic.domain.history.ReadingDay
import java.time.Duration
import java.time.LocalDate

const val READING_WEEK_DAYS = 7
const val MIN_VISIBLE_BAR_FRACTION = 0.08f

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
    val readingWeek: ReadingWeekSnapshot,
)

data class ReadingWeekDay(
    val date: LocalDate,
    val duration: Duration,
)

data class ReadingWeekSnapshot(
    val days: List<ReadingWeekDay>,
    val totalDuration: Duration,
    val streakDays: Int,
    val maxDuration: Duration,
) {
    fun barFractions(): List<Float> = days.map { day ->
        when {
            day.duration.isZero || maxDuration.isZero -> 0f
            else -> (day.duration.toMillis().toFloat() / maxDuration.toMillis().toFloat())
                .coerceAtLeast(MIN_VISIBLE_BAR_FRACTION)
        }
    }
}

fun buildStatsSnapshot(
    stats: LibraryStats,
    readingDays: List<ReadingDay>,
    today: LocalDate,
): PaperStatsSnapshot = PaperStatsSnapshot(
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
    readingWeek = buildReadingWeek(readingDays, today),
)

fun buildReadingWeek(readingDays: List<ReadingDay>, today: LocalDate): ReadingWeekSnapshot {
    val durations = readingDays
        .groupBy { it.date }
        .mapValues { (_, days) -> days.fold(Duration.ZERO) { total, day -> total.plus(day.duration) } }
    val days = (READING_WEEK_DAYS - 1 downTo 0).map { daysAgo ->
        val date = today.minusDays(daysAgo.toLong())
        ReadingWeekDay(date, durations[date] ?: Duration.ZERO)
    }
    return ReadingWeekSnapshot(
        days = days,
        totalDuration = days.fold(Duration.ZERO) { total, day -> total.plus(day.duration) },
        streakDays = readingStreak(durations, today),
        maxDuration = days.maxOfOrNull { it.duration } ?: Duration.ZERO,
    )
}

private fun readingStreak(durations: Map<LocalDate, Duration>, today: LocalDate): Int {
    fun read(date: LocalDate) = durations[date]?.isZero == false
    var day = if (read(today)) today else today.minusDays(1)
    var streak = 0
    while (read(day)) {
        streak++
        day = day.minusDays(1)
    }
    return streak
}
