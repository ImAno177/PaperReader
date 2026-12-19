package dev.paperreader.app.ui.screen

import dev.paperreader.app.ui.model.ReadingHistoryUi
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class HistorySearchTest {
    private val entries = listOf(
        entry("w1", "Attention Is All You Need"),
        entry("w2", "Deep Residual Learning"),
        entry("w3", "attention maps in vision"),
    )

    @Test
    fun `blank query keeps every entry in chronological input order`() {
        assertEquals(entries, filterHistoryEntries(entries, ""))
        assertEquals(entries, filterHistoryEntries(entries, "   "))
    }

    @Test
    fun `query matches title substrings case-insensitively`() {
        assertEquals(
            listOf("w1", "w3"),
            filterHistoryEntries(entries, "ATTENTION").map { it.workId },
        )
        assertEquals(
            listOf("w2"),
            filterHistoryEntries(entries, "residual learn").map { it.workId },
        )
    }

    @Test
    fun `query is trimmed before matching`() {
        assertEquals(
            listOf("w2"),
            filterHistoryEntries(entries, "  residual  ").map { it.workId },
        )
    }

    @Test
    fun `no match returns an empty list`() {
        assertEquals(emptyList<ReadingHistoryUi>(), filterHistoryEntries(entries, "quantum"))
    }

    private fun entry(workId: String, title: String) = ReadingHistoryUi(
        workId = workId,
        title = title,
        lastReadAt = Instant.parse("2026-08-21T08:00:00Z"),
        totalReadDuration = Duration.ofMinutes(5),
        sessionCount = 1,
        progression = 0f,
    )
}
