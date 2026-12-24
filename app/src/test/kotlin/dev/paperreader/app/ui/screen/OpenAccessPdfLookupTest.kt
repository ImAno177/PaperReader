package dev.paperreader.app.ui.screen

import dev.paperreader.app.ui.model.ManifestationUi
import dev.paperreader.app.ui.model.PaperUi
import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.ManifestationType
import dev.paperreader.logic.domain.PaperIdentifier
import dev.paperreader.logic.domain.ReadingStatus
import dev.paperreader.logic.provider.InstalledProvider
import dev.paperreader.logic.provider.ProviderDescriptor
import dev.paperreader.logic.provider.ProviderManagerState
import dev.paperreader.logic.provider.ProviderOrigin
import dev.paperreader.logic.provider.ProviderRole
import dev.paperreader.logic.usecase.OpenAccessPdfFailure
import dev.paperreader.logic.usecase.OpenAccessPdfResult
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAccessPdfLookupTest {
    @Test
    fun `lookup is offered for a DOI paper without a pdf when a content source supports DOI`() {
        assertTrue(paper(doi(), pdfUrl = null).canFindOpenAccessPdf(setOf(IdentifierType.DOI)))
    }

    @Test
    fun `lookup is hidden when the paper already has a safe https pdf`() {
        assertFalse(paper(doi(), pdfUrl = "https://example.org/a.pdf").canFindOpenAccessPdf(setOf(IdentifierType.DOI)))
    }

    @Test
    fun `an http pdf does not count as a safe pdf`() {
        assertTrue(paper(doi(), pdfUrl = "http://example.org/a.pdf").canFindOpenAccessPdf(setOf(IdentifierType.DOI)))
    }

    @Test
    fun `lookup is hidden without a DOI or PMID`() {
        val arxivOnly = paper(listOf(PaperIdentifier(IdentifierType.ARXIV, "1706.03762")), pdfUrl = null)

        assertFalse(arxivOnly.canFindOpenAccessPdf(setOf(IdentifierType.ARXIV, IdentifierType.DOI)))
    }

    @Test
    fun `lookup is hidden when no enabled content source supports the identifier`() {
        assertFalse(paper(doi(), pdfUrl = null).canFindOpenAccessPdf(setOf(IdentifierType.ARXIV)))
    }

    @Test
    fun `provider lookup types ignore disabled and metadata only providers`() {
        val state = ProviderManagerState(
            installed = listOf(
                installed("openalex", ProviderRole.CONTENT_SOURCE, setOf(IdentifierType.DOI, IdentifierType.PMID, IdentifierType.ARXIV)),
                installed("disabled", ProviderRole.CONTENT_SOURCE, setOf(IdentifierType.PMID)),
                installed("metadata", ProviderRole.METADATA_ENGINE, setOf(IdentifierType.DOI)),
            ),
            disabledProviderIds = setOf("disabled"),
        )

        assertEquals(setOf(IdentifierType.DOI, IdentifierType.PMID), providerLookupTypes(state))
    }

    @Test
    fun `status stays visible after the only source is disabled`() {
        val section = OpenAccessPdfSection(state = OpenAccessPdfUiState.NoSource, lookupTypes = emptySet())

        assertTrue(section.isVisibleFor(paper(doi(), pdfUrl = null)))
        assertFalse(OpenAccessPdfSection().isVisibleFor(paper(doi(), pdfUrl = null)))
    }

    @Test
    fun `use case results map to section states`() {
        assertEquals(OpenAccessPdfUiState.Found, OpenAccessPdfResult.Found.toUiState())
        assertEquals(OpenAccessPdfUiState.Found, OpenAccessPdfResult.AlreadyAvailable.toUiState())
        assertEquals(OpenAccessPdfUiState.NotFound, OpenAccessPdfResult.NotFound.toUiState())
        assertEquals(OpenAccessPdfUiState.NoSource, OpenAccessPdfResult.NoSource.toUiState())
        assertEquals(
            OpenAccessPdfUiState.Failed(OpenAccessPdfFailure.RATE_LIMITED),
            OpenAccessPdfResult.Failed(OpenAccessPdfFailure.RATE_LIMITED).toUiState(),
        )
    }

    @Test
    fun `controller reports searching once and then the result`() = runTest {
        val gate = CompletableDeferred<OpenAccessPdfResult>()
        var calls = 0
        val controller = OpenAccessPdfLookupController(this) {
            calls++
            gate.await()
        }

        controller.start()
        controller.start()
        assertEquals(OpenAccessPdfUiState.Searching, controller.state.value)

        gate.complete(OpenAccessPdfResult.NotFound)
        advanceUntilIdle()

        assertEquals(OpenAccessPdfUiState.NotFound, controller.state.value)
        assertEquals(1, calls)
    }

    @Test
    fun `controller maps an unexpected failure to unavailable so Retry can run again`() = runTest {
        var calls = 0
        val controller = OpenAccessPdfLookupController(this) {
            calls++
            if (calls == 1) error("boom") else OpenAccessPdfResult.NotFound
        }

        controller.start()
        advanceUntilIdle()
        assertEquals(OpenAccessPdfUiState.Failed(OpenAccessPdfFailure.UNAVAILABLE), controller.state.value)

        controller.start()
        advanceUntilIdle()
        assertEquals(OpenAccessPdfUiState.NotFound, controller.state.value)
        assertEquals(2, calls)
    }

    private fun doi() = listOf(PaperIdentifier(IdentifierType.DOI, "10.1000/example"))

    private fun installed(id: String, role: ProviderRole, types: Set<IdentifierType>) = InstalledProvider(
        descriptor = ProviderDescriptor(
            id = id,
            displayName = id,
            minimumRequestIntervalMillis = 0,
            roles = setOf(role),
            identifierLookupTypes = types,
        ),
        origin = ProviderOrigin.BUILT_IN,
    )

    private fun paper(identifiers: List<PaperIdentifier>, pdfUrl: String?): PaperUi = PaperUi(
        id = "work-1",
        title = "Paper",
        authors = emptyList(),
        savedAt = Instant.EPOCH,
        updatedAt = Instant.EPOCH,
        publishedDate = null,
        sources = listOf("semanticscholar"),
        primaryIdentifier = identifiers.firstOrNull(),
        identifiers = identifiers,
        abstractText = null,
        progress = 0f,
        status = ReadingStatus.UNREAD,
        subjects = emptyList(),
        manifestations = listOf(
            ManifestationUi(
                id = "m-1",
                type = ManifestationType.VERSION_OF_RECORD,
                source = "semanticscholar",
                version = null,
                publishedDate = null,
                landingPageUrl = "https://example.org/landing",
                pdfUrl = pdfUrl,
                license = null,
                localCopy = null,
            ),
        ),
    )
}
