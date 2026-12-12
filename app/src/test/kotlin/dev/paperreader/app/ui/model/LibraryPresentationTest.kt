package dev.paperreader.app.ui.model

import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.PaperIdentifier
import dev.paperreader.logic.domain.ReadingStatus
import dev.paperreader.logic.provider.RemotePaper
import dev.paperreader.logic.usecase.SearchResultCluster
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryPresentationTest {
    @Test
    fun `library layout defaults safely and round trips storage keys`() {
        assertEquals(LibraryLayout.LIST, LibraryLayout.fromStorageKey(null))
        assertEquals(LibraryLayout.LIST, LibraryLayout.fromStorageKey("unknown"))
        LibraryLayout.entries.forEach { layout ->
            assertEquals(layout, LibraryLayout.fromStorageKey(layout.storageKey))
        }
    }

    @Test
    fun `collection filter includes only explicitly assigned papers`() {
        val inCollection = paper(
            id = "in-collection",
            title = "Assigned paper",
            savedAt = Instant.parse("2025-01-01T00:00:00Z"),
        ).copy(collectionIds = setOf(7L, 9L))
        val outsideCollection = paper(
            id = "outside-collection",
            title = "Unassigned paper",
            savedAt = Instant.parse("2025-01-02T00:00:00Z"),
        )

        val filtered = listOf(inCollection, outsideCollection).filterAndSortLibrary(
            query = "",
            statusFilter = LibraryStatusFilter.ALL,
            sortOrder = LibrarySortOrder.RECENTLY_SAVED,
            collectionId = 7L,
        )

        assertEquals(listOf("in-collection"), filtered.map(PaperUi::id))
    }

    @Test
    fun `provider ids use product display names without changing unknown ids`() {
        assertEquals("arXiv", "arxiv".displayProviderName())
        assertEquals("Semantic Scholar", "semanticscholar".displayProviderName())
        assertEquals("Europe PMC", "europepmc".displayProviderName())
        assertEquals("community.example", "community.example".displayProviderName())
    }

    @Test
    fun `legacy provider urls are filtered before reaching an external intent`() {
        assertEquals("https://arxiv.org/pdf/1706.03762", "https://arxiv.org/pdf/1706.03762".safeWebUrlOrNull())
        assertEquals(null, "file:///private/paper.pdf".safeWebUrlOrNull())
        assertEquals(null, "intent://host/#Intent;end".safeWebUrlOrNull())
    }

    @Test
    fun `presentation dates stay English when the device locale is Vietnamese`() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("vi-VN"))
            assertEquals("Jun 12, 2017", LocalDate.of(2017, 6, 12).toEnglishDisplayDate())
            assertEquals(
                "Jun 12, 2017, 3:30\u202FPM",
                Instant.parse("2017-06-12T15:30:00Z").toEnglishDisplayDateTime(ZoneOffset.UTC),
            )
        } finally {
            Locale.setDefault(original)
        }
    }

    @Test
    fun `filters across metadata and reading state`() {
        val unread = paper(
            id = "unread",
            title = "Attention Is All You Need",
            authors = listOf("Ashish Vaswani"),
            subjects = listOf("Machine Learning"),
            identifier = PaperIdentifier(IdentifierType.ARXIV, "1706.03762"),
            status = ReadingStatus.UNREAD,
        )
        val reading = paper(
            id = "reading",
            title = "A different paper",
            authors = listOf("Ada Lovelace"),
            subjects = listOf("Systems"),
            identifier = PaperIdentifier(IdentifierType.DOI, "10.1000/example"),
            status = ReadingStatus.READING,
        )

        val byAuthor = listOf(unread, reading).filterAndSortLibrary(
            query = "lovelace",
            statusFilter = LibraryStatusFilter.ALL,
            sortOrder = LibrarySortOrder.TITLE,
        )
        val byIdentifier = listOf(unread, reading).filterAndSortLibrary(
            query = "1706.03762",
            statusFilter = LibraryStatusFilter.ALL,
            sortOrder = LibrarySortOrder.TITLE,
        )
        val byStatus = listOf(unread, reading).filterAndSortLibrary(
            query = "",
            statusFilter = LibraryStatusFilter.READING,
            sortOrder = LibrarySortOrder.TITLE,
        )

        assertEquals(listOf("reading"), byAuthor.map(PaperUi::id))
        assertEquals(listOf("unread"), byIdentifier.map(PaperUi::id))
        assertEquals(listOf("reading"), byStatus.map(PaperUi::id))
    }

    @Test
    fun `annotated filter includes highlights with or without notes`() {
        val plain = paper(id = "plain", title = "Plain")
        val annotated = paper(id = "annotated", title = "Annotated").copy(annotationCount = 2)

        val filtered = listOf(plain, annotated).filterAndSortLibrary(
            query = "",
            statusFilter = LibraryStatusFilter.ANNOTATED,
            sortOrder = LibrarySortOrder.TITLE,
        )

        assertEquals(listOf("annotated"), filtered.map(PaperUi::id))
    }

    @Test
    fun `sort orders are deterministic and keep missing publication dates last`() {
        val olderSave = paper(
            id = "z",
            title = "Zulu",
            savedAt = Instant.parse("2026-01-01T00:00:00Z"),
            publishedDate = LocalDate.of(2025, 1, 1),
        )
        val newerSave = paper(
            id = "a",
            title = "alpha",
            savedAt = Instant.parse("2026-02-01T00:00:00Z"),
            publishedDate = null,
        )

        assertEquals(
            listOf("a", "z"),
            listOf(olderSave, newerSave).filterAndSortLibrary(
                query = "",
                statusFilter = LibraryStatusFilter.ALL,
                sortOrder = LibrarySortOrder.RECENTLY_SAVED,
            ).map(PaperUi::id),
        )
        assertEquals(
            listOf("a", "z"),
            listOf(olderSave, newerSave).filterAndSortLibrary(
                query = "",
                statusFilter = LibraryStatusFilter.ALL,
                sortOrder = LibrarySortOrder.TITLE,
            ).map(PaperUi::id),
        )
        assertEquals(
            listOf("z", "a"),
            listOf(olderSave, newerSave).filterAndSortLibrary(
                query = "",
                statusFilter = LibraryStatusFilter.ALL,
                sortOrder = LibrarySortOrder.NEWEST_PUBLICATION,
            ).map(PaperUi::id),
        )
    }

    @Test
    fun `newest publication sort orders dated year-only and undated papers consistently`() {
        val exactNewest = paper(
            id = "exact-2026",
            title = "Exact 2026",
            publishedDate = LocalDate.of(2026, 3, 15),
        )
        val yearOnly2026 = paper(
            id = "year-2026",
            title = "Year-only 2026",
            publishedDate = null,
            publicationYear = 2026,
        )
        val exact2025 = paper(
            id = "exact-2025",
            title = "Exact 2025",
            publishedDate = LocalDate.of(2025, 11, 20),
        )
        val yearOnly2024 = paper(
            id = "year-2024",
            title = "Year-only 2024",
            publishedDate = null,
            publicationYear = 2024,
        )
        val undated = paper(
            id = "undated",
            title = "Undated",
            publishedDate = null,
            publicationYear = null,
        )

        val sorted = listOf(undated, yearOnly2024, yearOnly2026, exact2025, exactNewest).filterAndSortLibrary(
            query = "",
            statusFilter = LibraryStatusFilter.ALL,
            sortOrder = LibrarySortOrder.NEWEST_PUBLICATION,
        )

        assertEquals(
            listOf("exact-2026", "year-2026", "exact-2025", "year-2024", "undated"),
            sorted.map(PaperUi::id),
        )
    }

    @Test
    fun `query matching handles title, fields, cross-author whitespace queries, and misses`() {
        val attention = paper(
            id = "attention",
            title = "Attention Is All You Need",
            authors = listOf("Ashish Vaswani", "Noam Shazeer"),
            subjects = listOf("Machine Learning", "Natural Language Processing"),
            identifier = PaperIdentifier(IdentifierType.ARXIV, "1706.03762"),
        )
        val other = paper(
            id = "other",
            title = "Deep Residual Learning",
            authors = listOf("Kaiming He"),
            subjects = listOf("Computer Vision"),
            identifier = PaperIdentifier(IdentifierType.DOI, "10.1109/cvpr.2016.90"),
        )
        val library = listOf(attention, other)

        fun queryIds(q: String): List<String> = library.filterAndSortLibrary(
            query = q,
            statusFilter = LibraryStatusFilter.ALL,
            sortOrder = LibrarySortOrder.TITLE,
        ).map(PaperUi::id)

        assertEquals(listOf("attention"), queryIds("attention"))
        assertEquals(listOf("attention"), queryIds("shazeer"))
        assertEquals(listOf("attention"), queryIds("Vaswani Noam"))
        assertEquals(listOf("attention"), queryIds("Language"))
        assertEquals(listOf("other"), queryIds("cvpr.2016"))
        assertEquals(emptyList<String>(), queryIds("unmatched-query"))
    }

    @Test
    fun `exact key index handles empty fast paths and matches persistedSavedWorkIds`() {
        val arxivId = PaperIdentifier(IdentifierType.ARXIV, "2401.12345")
        val savedPaper = paper(id = "work-1", title = "Indexed Paper", identifier = arxivId)
        val matchingResult = SearchResultCluster(
            listOf(RemotePaper("arxiv", "2401.12345v2", "Indexed Paper", identifiers = setOf(arxivId))),
        ).toSearchPaperUi()
        val unsavedResult = SearchResultCluster(
            listOf(RemotePaper("arxiv", "9999.00001", "Other Paper")),
        ).toSearchPaperUi()
        val library = listOf(savedPaper)
        val results = listOf(matchingResult, unsavedResult)

        assertEquals(emptyMap<String, String>(), persistedSavedWorkIds(emptyList(), library))
        assertEquals(emptyMap<String, String>(), persistedSavedWorkIds(results, emptyList()))
        assertEquals(emptyMap<String, String>(), persistedSavedWorkIdsFromIndex(emptyList(), emptyMap()))

        val index = buildLibraryExactKeyIndex(library)
        val fromIndex = persistedSavedWorkIdsFromIndex(results, index)
        assertEquals(persistedSavedWorkIds(results, library), fromIndex)
        assertTrue(fromIndex[matchingResult.key] == "work-1")
    }

    private fun paper(
        id: String,
        title: String,
        authors: List<String> = emptyList(),
        subjects: List<String> = emptyList(),
        identifier: PaperIdentifier? = null,
        status: ReadingStatus = ReadingStatus.UNREAD,
        savedAt: Instant = Instant.parse("2026-01-01T00:00:00Z"),
        publishedDate: LocalDate? = LocalDate.of(2026, 1, 1),
        publicationYear: Int? = null,
    ) = PaperUi(
        id = id,
        title = title,
        authors = authors,
        savedAt = savedAt,
        updatedAt = savedAt,
        publishedDate = publishedDate,
        publicationYear = publicationYear,
        sources = emptyList(),
        primaryIdentifier = identifier,
        identifiers = listOfNotNull(identifier),
        abstractText = null,
        progress = 0f,
        status = status,
        subjects = subjects,
        manifestations = emptyList(),
    )
}
