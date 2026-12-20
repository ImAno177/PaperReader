package dev.paperreader.app.ui.screen

import dev.paperreader.logic.domain.Annotation
import dev.paperreader.logic.domain.LibraryAnnotation
import dev.paperreader.logic.domain.WorkId
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HighlightsPresentationTest {
    private val documentSha = "a".repeat(64)

    @Test
    fun emptyLibraryHasNoEntries() {
        assertEquals(emptyList<HighlightEntry>(), buildHighlightEntries(emptyList()))
    }

    @Test
    fun entriesAreNewestFirstAcrossPapersWithTitleQuoteAndOptionalNote() {
        val entries = buildHighlightEntries(
            listOf(
                row(id = "ann-old", work = "work-a", title = "Alpha paper", createdAt = 100, note = "older note"),
                row(id = "ann-new", work = "work-b", title = "Beta paper", createdAt = 300, note = null),
                row(id = "ann-mid", work = "work-a", title = "Alpha paper", createdAt = 200, note = "middle"),
            ),
        )

        assertEquals(listOf("ann-new", "ann-mid", "ann-old"), entries.map(HighlightEntry::annotationId))
        assertEquals(listOf("Beta paper", "Alpha paper", "Alpha paper"), entries.map(HighlightEntry::paperTitle))
        assertEquals(listOf("work-b", "work-a", "work-a"), entries.map(HighlightEntry::workId))
        assertEquals("quote ann-new", entries.first().quote)
        assertNull(entries.first().note)
        assertEquals("older note", entries.last().note)
    }

    @Test
    fun equalTimestampsKeepAStableIdOrder() {
        val entries = buildHighlightEntries(
            listOf(
                row(id = "ann-b", work = "work-a", title = "Alpha paper", createdAt = 500, note = null),
                row(id = "ann-a", work = "work-a", title = "Alpha paper", createdAt = 500, note = null),
            ),
        )

        assertEquals(listOf("ann-a", "ann-b"), entries.map(HighlightEntry::annotationId))
    }

    private fun row(id: String, work: String, title: String, createdAt: Long, note: String?) = LibraryAnnotation(
        annotation = Annotation(
            id = id,
            workId = WorkId(work),
            documentSha256 = documentSha,
            blockId = "prx-b00001",
            startOffset = 0,
            endOffset = 5,
            quotePrefix = "",
            quoteExact = "quote $id",
            quoteSuffix = "",
            pageIndex = null,
            note = note,
            color = "highlight",
            createdAt = Instant.ofEpochMilli(createdAt),
            updatedAt = Instant.ofEpochMilli(createdAt),
        ),
        paperTitle = title,
    )
}
