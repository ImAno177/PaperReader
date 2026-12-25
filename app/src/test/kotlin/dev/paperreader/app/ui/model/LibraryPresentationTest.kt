package dev.paperreader.app.ui.model

import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.LibraryHighlightText
import dev.paperreader.logic.domain.LibraryPaper
import dev.paperreader.logic.domain.ManifestationType
import dev.paperreader.logic.domain.PaperIdentifier
import dev.paperreader.logic.domain.PaperWork
import dev.paperreader.logic.domain.ReadingStatus
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.provider.RemotePaper
import dev.paperreader.logic.usecase.SearchResultCluster
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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

        val filtered = listOf(inCollection, outsideCollection).filterLibrary(
            query = "",
            statusFilter = LibraryStatusFilter.ALL,
            collectionId = 7L,
        )

        assertEquals(listOf("in-collection"), filtered.map(PaperUi::id))
    }

    @Test
    fun `results cache returns stored results only for the same list and sort order`() {
        val papers = listOf(paper(id = "a", title = "A paper"), paper(id = "b", title = "B paper"))
        val equalCopy = papers.toList()
        val cache = LibraryResultsCache()
        val base = LibraryResults(papers)
        cache.storeBase(papers, LibrarySortOrder.TITLE, base)

        assertSame(base, cache.base(papers, LibrarySortOrder.TITLE))
        assertNull(cache.base(equalCopy, LibrarySortOrder.TITLE))
        assertNull(cache.base(papers, LibrarySortOrder.RECENTLY_SAVED))

        val filtered = base.filter("a", LibraryStatusFilter.ALL, null)
        cache.storeFiltered(base, filtered)
        assertSame(filtered, cache.filtered(base))

        val newBase = LibraryResults(equalCopy)
        cache.storeBase(equalCopy, LibrarySortOrder.TITLE, newBase)
        assertNull(cache.base(papers, LibrarySortOrder.TITLE))
        assertNull(cache.filtered(newBase))
        assertNull(cache.filtered(base))
        assertEquals(equalCopy.statusCounts(), cache.statusCounts(equalCopy))
    }

    @Test
    fun `tag ids collect every tag in the library once`() {
        val papers = listOf(
            paper(id = "one", title = "One").copy(tags = listOf(PaperTagUi(1L, "Methods"), PaperTagUi(2L, "To read"))),
            paper(id = "two", title = "Two").copy(tags = listOf(PaperTagUi(2L, "To read"))),
            paper(id = "none", title = "None"),
        )

        assertEquals(setOf(1L, 2L), papers.tagIds())
        assertEquals(emptySet<Long>(), emptyList<PaperUi>().tagIds())
    }

    @Test
    fun `tag filter matches any selected tag and combines with status and search`() {
        val methods = PaperTagUi(1L, "Methods")
        val toRead = PaperTagUi(2L, "To read")
        val papers = listOf(
            paper(id = "methods", title = "Methods paper").copy(tags = listOf(methods)),
            paper(id = "both", title = "Both paper", status = ReadingStatus.READING)
                .copy(tags = listOf(methods, toRead)),
            paper(id = "untagged", title = "Untagged paper"),
        )

        fun ids(tagIds: Set<Long>, query: String = "", status: LibraryStatusFilter = LibraryStatusFilter.ALL) =
            papers.filterLibrary(query, status, tagIds = tagIds).map(PaperUi::id)

        assertEquals(listOf("methods", "both"), ids(setOf(1L)))
        assertEquals(listOf("both"), ids(setOf(2L)))
        assertEquals(listOf("methods", "both"), ids(setOf(1L, 2L)))
        assertEquals(listOf("both"), ids(setOf(2L), status = LibraryStatusFilter.READING))
        assertEquals(emptyList<String>(), ids(setOf(1L), status = LibraryStatusFilter.FINISHED))
        assertEquals(listOf("both"), ids(setOf(2L), query = "both"))
        assertEquals(emptyList<String>(), ids(setOf(1L), query = "untagged"))
        assertEquals(papers.map(PaperUi::id), ids(emptySet()))

        var results = LibraryResults(papers)
        results = results.filter("", LibraryStatusFilter.ALL, null, setOf(1L))
        assertEquals(listOf("methods", "both"), results.visible.map(PaperUi::id))
        assertTrue(results.matches("", LibraryStatusFilter.ALL, null, setOf(1L)))
        results = results.filter("", LibraryStatusFilter.ALL, null, emptySet())
        assertEquals(papers, results.visible)
    }

    @Test
    fun `library search matches paper tag names case insensitively`() {
        val tagged = paper(id = "tagged", title = "Unrelated title").copy(tags = listOf(PaperTagUi(2L, "To read")))
        val plain = paper(id = "plain", title = "Another title")

        assertEquals(listOf("tagged"), listOf(tagged, plain).filterLibrary("TO READ", LibraryStatusFilter.ALL).map(PaperUi::id))
        assertEquals(listOf("tagged"), listOf(tagged, plain).filterLibrary("read", LibraryStatusFilter.ALL).map(PaperUi::id))
    }

    @Test
    fun `library search matches the same titles as ignore case contains`() {
        val alphabet = (
            "aAbBiIıİkKsSßẞςσΣµμΜÅåÅ" +
                "ﬁǅǆĐđÿŸ学ệỆộỘĂăƠơ" +
                "\u0065\u0323\u0302\u0301\u0302\u0323" +
                "Ⴀⴀა" +
                "Ꭰꭰ" +
                "\uD801\uDC00\uD801\uDC28\uD801\uDCB0\uD801\uDCD8" +
                "\uD83A\uDD00\uD83A\uDD22\uD83A\uDD21\uD83A\uDD43"
            ).codePoints().toArray() + (0x104B0..0x104FB).toList().toIntArray() +
            (0x118A0..0x118DF).toList().toIntArray() +
            (0x1E900..0x1E943).toList().toIntArray()
        val random = Random(7)
        fun randomText(maximum: Int): String = buildString {
            repeat(1 + random.nextInt(maximum)) { appendCodePoint(alphabet[random.nextInt(alphabet.size)]) }
        }
        repeat(2_000) {
            val title = randomText(6)
            val query = randomText(3)
            val matched = listOf(paper(id = "paper", title = title)).filterLibrary(query, LibraryStatusFilter.ALL).isNotEmpty()
            assertEquals("title=$title query=$query", title.contains(query, ignoreCase = true), matched)
        }
    }

    @Test
    fun `library search matches every supplementary code point case pair`() {
        val started = System.nanoTime()
        for (codePoint in 0x10000..0x1FFFF) {
            val character = String(Character.toChars(codePoint))
            val upper = String(Character.toChars(Character.toUpperCase(codePoint)))
            val lower = String(Character.toChars(Character.toLowerCase(codePoint)))
            for (query in listOf(character, upper, lower)) {
                val title = "x${character}y"
                val matched = listOf(paper(id = "paper", title = title)).filterLibrary(query, LibraryStatusFilter.ALL).isNotEmpty()
                assertEquals("title=$title query=$query", title.contains(query, ignoreCase = true), matched)
            }
        }
        assertTrue(System.nanoTime() - started < 10_000_000_000L)
    }

    @Test
    fun `tag choices list each tag once in name order`() {
        val papers = listOf(
            paper(id = "a", title = "A").copy(tags = listOf(PaperTagUi(3L, "zeta"), PaperTagUi(1L, "Alpha"))),
            paper(id = "b", title = "B").copy(tags = listOf(PaperTagUi(1L, "Alpha"))),
        )

        assertEquals(listOf("Alpha", "zeta"), papers.tagChoices().map(PaperTagUi::name))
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
    fun `presentation dates follow the requested app locale`() {
        assertEquals("Jun 12, 2017", LocalDate.of(2017, 6, 12).toDisplayDate(Locale.ENGLISH))
        assertEquals("12 thg 6, 2017", LocalDate.of(2017, 6, 12).toDisplayDate(Locale.forLanguageTag("vi")))
        assertEquals(
            "Jun 12, 2017, 3:30\u202FPM",
            Instant.parse("2017-06-12T15:30:00Z").toDisplayDateTime(Locale.ENGLISH, ZoneOffset.UTC),
        )
    }

    @Test
    fun `filters across metadata and reading state`() {
        val unread = paper(
            id = "unread",
            title = "Attention Is All You Need",
            authors = listOf("Ashish Vaswani"),
            subjects = listOf("Machine Learning", "AI"),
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

        val byAuthor = listOf(unread, reading).filterLibrary(
            query = "lovelace",
            statusFilter = LibraryStatusFilter.ALL,
        )
        val byIdentifier = listOf(unread, reading).filterLibrary(
            query = "1706.03762",
            statusFilter = LibraryStatusFilter.ALL,
        )
        val byStatus = listOf(unread, reading).filterLibrary(
            query = "",
            statusFilter = LibraryStatusFilter.READING,
        )

        val byPhrase = listOf(unread, reading).filterLibrary(
            query = "  learning Ai  ",
            statusFilter = LibraryStatusFilter.ALL,
        )

        assertEquals(listOf(unread), byPhrase)
        assertEquals(listOf("reading"), byAuthor.map(PaperUi::id))
        assertEquals(listOf("unread"), byIdentifier.map(PaperUi::id))
        assertEquals(listOf("reading"), byStatus.map(PaperUi::id))

        val papers = listOf(unread, reading.copy(collectionIds = setOf(5L)))
        var results = LibraryResults(papers)
        for (text in listOf("le", "learning", "learning ai", "learning aids", "le", "ada", "DOI:10", "")) {
            results = results.filter(text, LibraryStatusFilter.ALL, null)
            assertEquals(papers.filterLibrary(text, LibraryStatusFilter.ALL), results.visible)
        }
        results = results.filter("", LibraryStatusFilter.READING, 5L)
        assertEquals(listOf(papers.last()), results.visible)
        results = results.filter("", LibraryStatusFilter.UNREAD, null)
        assertEquals(listOf(unread), results.visible)
        assertEquals(papers, results.filter("", LibraryStatusFilter.ALL, null).visible)
    }

    @Test
    fun `annotated filter includes highlights with or without notes`() {
        val plain = paper(id = "plain", title = "Plain")
        val annotated = paper(id = "annotated", title = "Annotated").copy(annotationCount = 2)

        val filtered = listOf(plain, annotated).filterLibrary(
            query = "",
            statusFilter = LibraryStatusFilter.ANNOTATED,
        )

        assertEquals(listOf("annotated"), filtered.map(PaperUi::id))
        val downloaded = paper(id = "downloaded", title = "Downloaded").copy(
            manifestations = listOf(manifestation("pdf", localCopy = LocalCopyUi("a".repeat(64), 10, Instant.EPOCH))),
        )
        val remoteOnly = paper(id = "remote", title = "Remote").copy(manifestations = listOf(manifestation("html")))
        assertEquals(
            listOf("downloaded"),
            listOf(plain, downloaded, remoteOnly).filterLibrary("", LibraryStatusFilter.DOWNLOADED).map(PaperUi::id),
        )
        val papers = listOf(plain, annotated, downloaded, remoteOnly, plain.copy(status = ReadingStatus.FINISHED))
        val counts = papers.statusCounts()
        LibraryStatusFilter.entries.forEach { filter ->
            assertEquals(papers.filterLibrary("", filter).size, counts.getValue(filter))
        }
    }

    @Test
    fun `continue reading returns to the document that holds the progress`() {
        val copy = LocalCopyUi("a".repeat(64), 10, Instant.EPOCH)
        val paper = paper(id = "paper", title = "Paper").copy(
            manifestations = listOf(
                manifestation("v2").copy(source = "arxiv"),
                manifestation("v1", localCopy = copy).copy(source = "arxiv"),
            ),
        )
        val pdf = paper.copy(lastReadManifestationId = "v1", lastReadInPdf = true)

        assertEquals(PaperReadingTarget("v1", pdf = true), pdf.readingTarget(resume = true))
        assertEquals(PaperReadingTarget("v2", pdf = false), pdf.readingTarget(resume = false))
        assertEquals(PaperReadingTarget("v1", pdf = false), pdf.copy(lastReadInPdf = false).readingTarget(resume = true))
        val removedCopy = pdf.copy(manifestations = pdf.manifestations.map { it.copy(localCopy = null) })
        assertEquals(PaperReadingTarget("v2", pdf = false), removedCopy.readingTarget(resume = true))
        assertEquals(null, paper.copy(manifestations = emptyList()).readingTarget(resume = true))
    }

    @Test
    fun `continue reading picks the latest unfinished paper in progress`() {
        val older = paper(id = "older", title = "Older", status = ReadingStatus.READING)
            .copy(progress = 0.4f, lastReadAt = Instant.parse("2026-02-01T00:00:00Z"))
        val latest = paper(id = "latest", title = "Latest", status = ReadingStatus.READING)
            .copy(progress = 0.2f, lastReadAt = Instant.parse("2026-02-03T00:00:00Z"))
        val finished = paper(id = "finished", title = "Finished", status = ReadingStatus.FINISHED)
            .copy(progress = 0.5f, lastReadAt = Instant.parse("2026-02-09T00:00:00Z"))
        val atEnd = paper(id = "end", title = "End", status = ReadingStatus.READING)
            .copy(progress = 1f, lastReadAt = Instant.parse("2026-02-08T00:00:00Z"))
        val unstarted = paper(id = "new", title = "New", status = ReadingStatus.READING)
            .copy(lastReadAt = Instant.parse("2026-02-07T00:00:00Z"))

        assertEquals("latest", listOf(older, latest, finished, atEnd, unstarted).continueReadingCandidate()?.id)
        assertEquals(null, listOf(finished, atEnd, unstarted).continueReadingCandidate())
    }

    @Test
    fun `recently read puts the latest reading first and never-read papers last`() {
        val neverRead = paper(id = "never", title = "Never", savedAt = Instant.parse("2026-03-01T00:00:00Z"))
        val readEarlier = paper(id = "earlier", title = "Earlier").copy(lastReadAt = Instant.parse("2026-02-01T00:00:00Z"))
        val readLatest = paper(id = "latest", title = "Latest").copy(lastReadAt = Instant.parse("2026-02-05T00:00:00Z"))

        assertEquals(
            listOf("latest", "earlier", "never"),
            listOf(neverRead, readEarlier, readLatest).sortedLibrary(LibrarySortOrder.RECENTLY_READ).map(PaperUi::id),
        )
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
            listOf(olderSave, newerSave).sortedLibrary(LibrarySortOrder.RECENTLY_SAVED).map(PaperUi::id),
        )
        assertEquals(
            listOf("a", "z"),
            listOf(olderSave, newerSave).sortedLibrary(LibrarySortOrder.TITLE).map(PaperUi::id),
        )
        assertEquals(
            listOf("z", "a"),
            listOf(olderSave, newerSave).sortedLibrary(LibrarySortOrder.NEWEST_PUBLICATION).map(PaperUi::id),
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

        val sorted = listOf(undated, yearOnly2024, yearOnly2026, exact2025, exactNewest).sortedLibrary(LibrarySortOrder.NEWEST_PUBLICATION)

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
            publishedDate = LocalDate.of(2017, 6, 12),
        ).copy(abstractText = "We propose a new network architecture.")
        val other = paper(
            id = "other",
            title = "Deep Residual Learning",
            authors = listOf("Kaiming He"),
            subjects = listOf("Computer Vision"),
            identifier = PaperIdentifier(IdentifierType.DOI, "10.1109/cvpr.2016.90"),
            publishedDate = null,
            publicationYear = 2015,
        )
        val library = listOf(attention, other)

        fun queryIds(q: String): List<String> = library.filterLibrary(
            query = q,
            statusFilter = LibraryStatusFilter.ALL,
        ).map(PaperUi::id)

        assertEquals(listOf("attention"), queryIds("attention"))
        assertEquals(listOf("attention"), queryIds("shazeer"))
        assertEquals(listOf("attention"), queryIds("Vaswani Noam"))
        assertEquals(listOf("attention"), queryIds("Language"))
        assertEquals(listOf("other"), queryIds("cvpr.2016"))
        assertEquals(listOf("attention"), queryIds("  NETWORK architecture  "))
        assertEquals(listOf("attention"), queryIds("2017"))
        assertEquals(listOf("other"), queryIds("2015"))
        assertEquals(emptyList<String>(), queryIds("2026"))
        assertEquals(emptyList<String>(), queryIds("unmatched-query"))
    }

    @Test
    fun `query matching includes highlight quotes and notes case-insensitively`() {
        val papers = listOf(libraryPaper("attention", "Attention"), libraryPaper("other", "Other"))
        val annotations = listOf(
            highlight("attention", quote = "Scaled dot-product attention"),
            highlight("attention", quote = "residual connections", note = "Key idea: skip paths"),
            highlight("other", quote = "unrelated sentence"),
        )

        fun queryIds(q: String): List<String> = papers.toPaperUis(annotations).filterLibrary(
            query = q,
            statusFilter = LibraryStatusFilter.ALL,
        ).map(PaperUi::id)

        assertEquals(listOf("attention"), queryIds("DOT-PRODUCT"))
        assertEquals(listOf("attention"), queryIds("residual"))
        assertEquals(listOf("attention"), queryIds("key IDEA"))
        assertEquals(listOf("attention"), queryIds("skip"))
        assertEquals(listOf("attention"), queryIds("skip paths"))
        assertEquals(listOf("other"), queryIds("unrelated"))
        assertEquals(emptyList<String>(), queryIds("missing phrase"))
        assertEquals(emptyList<String>(), queryIds("unmatched-query"))
    }

    @Test
    fun `search follows added and removed highlights on each paper`() {
        val papers = listOf(libraryPaper("attention", "Attention"))
        val dotProduct = highlight("attention", quote = "Scaled dot-product attention")
        val residual = highlight("attention", quote = "residual connections", note = "Revisit later")

        fun queryIds(annotations: List<LibraryHighlightText>, q: String): List<String> =
            papers.toPaperUis(annotations).filterLibrary(q, LibraryStatusFilter.ALL).map(PaperUi::id)

        assertEquals(emptyList<String>(), queryIds(emptyList(), "dot-product"))
        assertEquals(listOf("attention"), queryIds(listOf(dotProduct), "dot-product"))
        assertEquals(listOf("attention"), queryIds(listOf(dotProduct, residual), "dot-product"))
        assertEquals(listOf("attention"), queryIds(listOf(dotProduct, residual), "residual"))
        assertEquals(listOf("attention"), queryIds(listOf(residual), "revisit"))
        assertEquals(emptyList<String>(), queryIds(listOf(residual), "dot-product"))
        assertEquals(emptyList<String>(), queryIds(emptyList(), "residual"))
        assertEquals(emptyList<String>(), queryIds(emptyList(), "revisit"))
    }

    @Test
    fun `saved paper index matches versioned results and handles empty inputs`() {
        val arxivId = PaperIdentifier(IdentifierType.ARXIV, "2401.12345")
        val matchingResult = SearchResultCluster(
            listOf(RemotePaper("arxiv", "2401.12345v2", "Indexed Paper", identifiers = setOf(arxivId))),
        ).toSearchPaperUi()
        val unsavedResult = SearchResultCluster(
            listOf(RemotePaper("arxiv", "9999.00001", "Other Paper")),
        ).toSearchPaperUi()
        val results = listOf(matchingResult, unsavedResult)
        val index = SavedPaperIndex(mapOf(WorkId("work-1") to setOf(arxivId)))

        assertEquals(emptyMap<String, String>(), index.savedWorkIdsFor(emptyList()))
        assertEquals(emptyMap<String, String>(), SavedPaperIndex(emptyMap()).savedWorkIdsFor(results))
        assertEquals(mapOf(matchingResult.key to "work-1"), index.savedWorkIdsFor(results))
    }

    @Test
    fun citationUsesOnlyAvailableBibliographicFields() {
        val paper = paper("1", "Example", publishedDate = null)
        assertEquals("Example", paper.citationText())
        val cited = paper.copy(
            authors = listOf("A. Li", "B. Tran"),
            publicationYear = 2020,
            primaryIdentifier = PaperIdentifier(IdentifierType.DOI, "10.1000/example"),
            abstractText = "Excluded from the citation",
        )
        assertEquals("A. Li, B. Tran (2020). Example doi:10.1000/example", cited.citationText())
    }

    private fun libraryPaper(id: String, title: String) = LibraryPaper(
        work = PaperWork(
            id = WorkId(id),
            title = title,
            createdAt = Instant.parse("2026-01-01T00:00:00Z"),
            updatedAt = Instant.parse("2026-01-01T00:00:00Z"),
        ),
        manifestations = emptyList(),
    )

    private fun highlight(workId: String, quote: String, note: String? = null) = LibraryHighlightText(
        workId = WorkId(workId),
        quote = quote,
        note = note,
    )

    private fun manifestation(id: String, localCopy: LocalCopyUi? = null) = ManifestationUi(
        id = id,
        type = ManifestationType.PREPRINT,
        source = "arxiv",
        version = null,
        publishedDate = null,
        landingPageUrl = null,
        pdfUrl = null,
        license = null,
        localCopy = localCopy,
    )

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
