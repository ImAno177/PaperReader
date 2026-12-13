package dev.paperreader.app.ui.model

import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.PaperIdentifier
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.provider.RemotePaper
import dev.paperreader.logic.usecase.SearchResultCluster
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchPresentationTest {
    @Test
    fun `provider record aliases stay out of user facing identifiers`() {
        val arxiv = PaperIdentifier(IdentifierType.ARXIV, "2607.11940v1")
        val providerAlias = PaperIdentifier(IdentifierType.PROVIDER, "2607.11940v1", "arxiv")
        val ui = SearchResultCluster(
            listOf(
                RemotePaper(
                    providerId = "arxiv",
                    providerRecordId = "2607.11940v1",
                    title = "A paper",
                    identifiers = setOf(arxiv, providerAlias),
                ),
            ),
        ).toSearchPaperUi()

        assertEquals(listOf(arxiv), ui.identifiers)
        assertEquals(arxiv, ui.primaryIdentifier)
        assertTrue(ui.records.single().identifiers.contains(providerAlias))
    }

    @Test
    fun `incremental exact alias keeps the first result key`() {
        val doi = PaperIdentifier(IdentifierType.DOI, "10.1000/stable")
        val first = RemotePaper("arxiv", "2401.00001", "Stable result", identifiers = setOf(doi))
        val alias = RemotePaper("semanticscholar", "s2-1000", "Stable result", identifiers = setOf(doi))

        val initial = SearchResultCluster(listOf(first)).toSearchPaperUi()
        val enriched = SearchResultCluster(listOf(first, alias)).toSearchPaperUi()

        assertEquals("arxiv:2401.00001", initial.key)
        assertEquals(initial.key, enriched.key)
    }

    @Test
    fun `persisted arxiv alias marks a fresh versioned result as saved`() {
        val savedIdentifier = PaperIdentifier(IdentifierType.ARXIV, "1506.02640")
        val title = "You Only Look Once: Unified, Real-Time Object Detection"
        val doi = PaperIdentifier(IdentifierType.DOI, "10.1000/example")
        val provider = PaperIdentifier(IdentifierType.PROVIDER, "unrelated", "arxiv")
        val index = SavedPaperIndex(
            linkedMapOf(
                WorkId("work-z") to setOf(savedIdentifier),
                WorkId("work-yolo") to setOf(savedIdentifier, provider),
                WorkId("work-doi") to setOf(doi),
            ),
        )
        val versioned = SearchResultCluster(
            listOf(
                RemotePaper(
                    "arxiv",
                    "1506.02640v5",
                    title,
                    identifiers = setOf(PaperIdentifier(IdentifierType.ARXIV, "1506.02640v5")),
                ),
            ),
        ).toSearchPaperUi()
        val sameTitleWithoutAlias = SearchResultCluster(
            listOf(RemotePaper("arxiv", "unrelated", title)),
        ).toSearchPaperUi()

        val results = listOf(versioned, sameTitleWithoutAlias.copy(identifiers = listOf(provider)))
        assertEquals(mapOf(versioned.key to "work-yolo"), index.savedWorkIdsFor(results))
        val enriched = versioned.copy(identifiers = listOf(doi) + versioned.identifiers)
        assertEquals(mapOf(versioned.key to "work-yolo"), index.savedWorkIdsFor(listOf(enriched)))
        assertEquals(
            mapOf(versioned.key to "work-doi"),
            index.savedWorkIdsFor(results, mapOf(versioned.key to "work-doi", "off-page" to "other")),
        )
        assertTrue(SavedPaperIndex(emptyMap()).savedWorkIdsFor(results).isEmpty())
    }
}
