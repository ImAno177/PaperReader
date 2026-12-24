package dev.paperreader.logic.domain

import dev.paperreader.logic.provider.RemotePaper
import dev.paperreader.logic.domain.normalizeTagName
import dev.paperreader.logic.domain.tagNameKey
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainModelsTest {
    private val now = Instant.parse("2026-08-14T00:00:00Z")
    private val workId = WorkId("work-1")
    private val manifestationId = ManifestationId("manifestation-1")
    private val sha = "a".repeat(64)

    @Test
    fun `tag names compare equal in composed and decomposed Unicode forms`() {
        val composed = "Nguy\u1ec5n"
        val decomposed = "Nguye\u0302\u0303n"

        assertTrue(composed != decomposed)
        assertEquals(composed, normalizeTagName(decomposed))
        assertEquals(tagNameKey(composed), tagNameKey(decomposed))
        assertEquals(tagNameKey("NGUY\u1ec4N"), tagNameKey(decomposed.uppercase()))
    }

    @Test
    fun `paper model invariants reject malformed values`() {
        assertThrows(IllegalArgumentException::class.java) { WorkId(" ") }
        assertThrows(IllegalArgumentException::class.java) { ManifestationId("") }
        assertThrows(IllegalArgumentException::class.java) { PaperIdentifier(IdentifierType.DOI, "x", "authority") }
        assertThrows(IllegalArgumentException::class.java) { PaperIdentifier(IdentifierType.PROVIDER, "x") }
        assertThrows(IllegalArgumentException::class.java) { PaperAuthor(" ") }
        assertThrows(IllegalArgumentException::class.java) {
            PaperWork(workId, " ", createdAt = now, updatedAt = now)
        }
        assertThrows(IllegalArgumentException::class.java) {
            PaperManifestation(manifestationId, workId, ManifestationType.PREPRINT, "", "record", updatedAt = now)
        }
        assertThrows(IllegalArgumentException::class.java) {
            PaperManifestation(manifestationId, workId, ManifestationType.PREPRINT, "arxiv", "", updatedAt = now)
        }
        assertThrows(IllegalArgumentException::class.java) {
            LocalPaperArtifact("id", manifestationId, "/paper", "bad", 1, "application/pdf", now)
        }
        assertThrows(IllegalArgumentException::class.java) {
            LocalPaperArtifact("id", manifestationId, "/paper", sha, 0, "application/pdf", now)
        }
        assertThrows(IllegalArgumentException::class.java) {
            LocalPaperArtifact("id", manifestationId, "/paper", sha, 1, "text/plain", now)
        }
        assertThrows(IllegalArgumentException::class.java) {
            LibraryPaper(PaperWork(workId, "Title", createdAt = now, updatedAt = now), emptyList(), annotationCount = -1)
        }
    }

    @Test
    fun `year only publications preserve precision and reject inconsistent dates`() {
        val work = PaperWork(workId, "Year only", createdAt = now, updatedAt = now, publicationYear = 2024)
        assertEquals(null, work.publishedDate)
        assertEquals(2024, work.publicationYear)
        assertThrows(IllegalArgumentException::class.java) { work.copy(publicationYear = 0) }
        assertThrows(IllegalArgumentException::class.java) {
            work.copy(publishedDate = LocalDate.of(2025, 2, 1))
        }
        assertThrows(IllegalArgumentException::class.java) {
            RemotePaper("fixture", "year", "Paper", publicationYear = 10000)
        }
    }

    @Test
    fun `reading and annotation models cover boundary values and failures`() {
        val locator = ReadingLocator(sha, "block", 0, 0, 0.0)
        assertEquals(0, locator.characterOffset)
        assertEquals(0, locator.pageIndex)
        assertEquals(1.0, ReadingLocator(progression = 1.0).progression, 0.0)
        assertThrows(IllegalArgumentException::class.java) { ReadingLocator(characterOffset = -1) }
        assertThrows(IllegalArgumentException::class.java) { ReadingLocator(pageIndex = -1) }
        assertThrows(IllegalArgumentException::class.java) { ReadingLocator(progression = 1.1) }

        val annotation = Annotation(
            id = "annotation-1",
            workId = workId,
            documentSha256 = sha,
            blockId = "block",
            startOffset = 0,
            endOffset = 4,
            quotePrefix = "",
            quoteExact = "Text",
            quoteSuffix = "",
            pageIndex = null,
            note = null,
            color = null,
            createdAt = now,
            updatedAt = now,
        )
        assertThrows(IllegalArgumentException::class.java) { annotation.copy(id = "") }
        assertThrows(IllegalArgumentException::class.java) { annotation.copy(documentSha256 = "bad") }
        assertThrows(IllegalArgumentException::class.java) { annotation.copy(endOffset = -1) }
        assertThrows(IllegalArgumentException::class.java) { annotation.copy(quoteExact = "") }
        assertThrows(IllegalArgumentException::class.java) { annotation.copy(pageIndex = -1) }
    }

    @Test
    fun `local PDF and saved-search value models expose deterministic identity and counts`() {
        assertTrue(localPdfSourceKey("content://paper").matches(Regex("[0-9a-f]{64}")))
        val remote = RemotePaper("arxiv", "1", "Paper")
        val searchId = SavedSearchId("search")
        val hit = SavedSearchHit(
            id = SavedSearchHitId("hit"),
            searchId = searchId,
            paper = remote,
            fingerprint = sha,
            firstSeenAt = now,
            lastSeenAt = now,
            unread = true,
        )
        val search = SavedSearch(
            id = searchId,
            queryText = "paper",
            sources = listOf(SavedSearchSource("arxiv", lastCheckedAt = now)),
            createdAt = now,
        )
        val feed = SavedSearchFeed(search, listOf(hit))
        assertEquals(now, search.lastCheckedAt)
        assertEquals(1, feed.unreadCount)
        assertEquals("paper", normalizeSavedSearchQuery("  paper  "))
        assertEquals(null, normalizeSavedSearchQuery(" "))
        assertFalse(normalizeSavedSearchQuery("x".repeat(MAX_SAVED_SEARCH_QUERY_LENGTH + 1)) != null)
        assertThrows(IllegalArgumentException::class.java) {
            SavedSearch(searchId, " paper ", listOf(SavedSearchSource("arxiv")), now)
        }
        assertThrows(IllegalArgumentException::class.java) {
            SavedSearch(searchId, "paper", emptyList(), now)
        }
        assertThrows(IllegalArgumentException::class.java) {
            SavedSearch(searchId, "paper", listOf(SavedSearchSource("arxiv"), SavedSearchSource("arxiv")), now)
        }
        assertThrows(IllegalArgumentException::class.java) {
            SavedSearchHit(SavedSearchHitId("hit"), searchId, remote, "bad", firstSeenAt = now, lastSeenAt = now, unread = false)
        }
        assertThrows(IllegalArgumentException::class.java) {
            SavedSearchHit(SavedSearchHitId("hit"), searchId, remote, sha, firstSeenAt = now, lastSeenAt = now.minusSeconds(1), unread = false)
        }
    }
}
