package dev.paperreader.logic.usecase

import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.ManifestationType
import dev.paperreader.logic.domain.PaperIdentifier
import dev.paperreader.logic.provider.MutableProviderManager
import dev.paperreader.logic.provider.ProviderException
import dev.paperreader.logic.provider.PaperProvider
import dev.paperreader.logic.provider.PaperSearchQuery
import dev.paperreader.logic.provider.ProviderCapability
import dev.paperreader.logic.provider.ProviderDescriptor
import dev.paperreader.logic.provider.ProviderPage
import dev.paperreader.logic.provider.ProviderRole
import dev.paperreader.logic.provider.RemoteManifestation
import dev.paperreader.logic.provider.RemotePaper
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadableManifestationResolverTest {
    @Test
    fun `identifier-only search record is enriched by an exact content source`() = runTest {
        val provider = FixtureProvider(
            id = "arxiv",
            identifierTypes = setOf(IdentifierType.ARXIV),
            result = RemotePaper(
                providerId = "arxiv",
                providerRecordId = "1706.03762v2",
                title = "Attention Is All You Need",
                identifiers = setOf(PaperIdentifier(IdentifierType.ARXIV, "1706.03762")),
                manifestations = listOf(
                    RemoteManifestation(
                        type = ManifestationType.PREPRINT,
                        version = "v2",
                        landingPageUrl = "https://arxiv.org/abs/1706.03762",
                        pdfUrl = "https://arxiv.org/pdf/1706.03762",
                    ),
                ),
            ),
        )
        val original = RemotePaper(
            providerId = "semanticscholar",
            providerRecordId = "s2-1",
            title = "Attention Is All You Need",
            identifiers = setOf(PaperIdentifier(IdentifierType.ARXIV, "1706.03762")),
        )

        val enriched = ReadableManifestationResolver(MutableProviderManager(listOf(provider))).enrich(original)

        assertEquals(listOf(original, provider.result), enriched)
        assertEquals("arxiv:1706.03762", provider.lastQuery?.text)
        assertEquals(5, provider.lastQuery?.limit)
    }

    @Test
    fun `metadata and discovery providers without content role are never queried`() = runTest {
        val provider = FixtureProvider(
            id = "metadata",
            roles = setOf(ProviderRole.METADATA_ENGINE),
            capabilities = setOf(ProviderCapability.METADATA_RESOLUTION),
            identifierTypes = setOf(IdentifierType.DOI),
            result = null,
        )
        val original = RemotePaper(
            providerId = "semanticscholar",
            providerRecordId = "s2-2",
            title = "Paper",
            identifiers = setOf(PaperIdentifier(IdentifierType.DOI, "10.1000/example")),
        )

        val enriched = ReadableManifestationResolver(MutableProviderManager(listOf(provider))).enrich(original)

        assertEquals(listOf(original), enriched)
        assertTrue(provider.lastQuery == null)
        assertTrue(provider.getCalls == 0)
    }

    @Test
    fun `provider failures leave the original metadata durable`() = runTest {
        val provider = FixtureProvider(
            id = "arxiv",
            identifierTypes = setOf(IdentifierType.ARXIV),
            failure = IllegalStateException("extension unavailable"),
        )
        val original = RemotePaper(
            providerId = "semanticscholar",
            providerRecordId = "s2-3",
            title = "Paper",
            identifiers = setOf(PaperIdentifier(IdentifierType.ARXIV, "1706.03762")),
        )

        assertEquals(
            listOf(original),
            ReadableManifestationResolver(MutableProviderManager(listOf(provider))).enrich(original),
        )
    }

    @Test
    fun `landing page only paper is enriched with an exact DOI pdf`() = runTest {
        val provider = FixtureProvider(
            id = "openalex",
            identifierTypes = setOf(IdentifierType.DOI),
            result = RemotePaper(
                providerId = "openalex",
                providerRecordId = "W1",
                title = "Paper",
                identifiers = setOf(PaperIdentifier(IdentifierType.DOI, "10.1000/example")),
                manifestations = listOf(
                    RemoteManifestation(
                        type = ManifestationType.VERSION_OF_RECORD,
                        landingPageUrl = "https://example.org/landing",
                        pdfUrl = "https://example.org/paper.pdf",
                    ),
                ),
            ),
        )
        val original = RemotePaper(
            providerId = "semanticscholar",
            providerRecordId = "s2-4",
            title = "Paper",
            identifiers = setOf(PaperIdentifier(IdentifierType.DOI, "10.1000/example")),
            manifestations = listOf(
                RemoteManifestation(
                    type = ManifestationType.VERSION_OF_RECORD,
                    landingPageUrl = "https://doi.org/10.1000/example",
                ),
            ),
        )

        val enriched = ReadableManifestationResolver(MutableProviderManager(listOf(provider))).enrich(original)

        assertEquals(listOf(original, provider.result), enriched)
        assertEquals("doi:10.1000/example", provider.lastQuery?.text)
    }

    @Test
    fun `paper with a safe https pdf is never queried`() = runTest {
        val provider = FixtureProvider(id = "openalex", identifierTypes = setOf(IdentifierType.DOI), result = null)
        val original = RemotePaper(
            providerId = "semanticscholar",
            providerRecordId = "s2-5",
            title = "Paper",
            identifiers = setOf(PaperIdentifier(IdentifierType.DOI, "10.1000/example")),
            manifestations = listOf(
                RemoteManifestation(type = ManifestationType.PREPRINT, pdfUrl = "https://example.org/paper.pdf"),
            ),
        )

        val enriched = ReadableManifestationResolver(MutableProviderManager(listOf(provider))).enrich(original)

        assertEquals(listOf(original), enriched)
        assertTrue(provider.lastQuery == null)
    }

    @Test
    fun `candidate without a pdf is not merged into a paper`() = runTest {
        val provider = FixtureProvider(
            id = "openalex",
            identifierTypes = setOf(IdentifierType.DOI),
            result = RemotePaper(
                providerId = "openalex",
                providerRecordId = "W2",
                title = "Paper",
                identifiers = setOf(PaperIdentifier(IdentifierType.DOI, "10.1000/example")),
                manifestations = listOf(
                    RemoteManifestation(type = ManifestationType.OTHER, landingPageUrl = "https://example.org/landing"),
                ),
            ),
        )
        val original = RemotePaper(
            providerId = "semanticscholar",
            providerRecordId = "s2-6",
            title = "Paper",
            identifiers = setOf(PaperIdentifier(IdentifierType.DOI, "10.1000/example")),
        )

        assertEquals(listOf(original), ReadableManifestationResolver(MutableProviderManager(listOf(provider))).enrich(original))
    }

    @Test
    fun `find reports an exact lookup with no content source as no source`() = runTest {
        val provider = FixtureProvider(id = "arxiv", identifierTypes = setOf(IdentifierType.ARXIV))

        val lookup = ReadableManifestationResolver(MutableProviderManager(listOf(provider))).find(doiPaper())

        assertEquals(OpenAccessPdfLookup.NoSource, lookup)
        assertTrue(provider.lastQuery == null)
    }

    @Test
    fun `find reports an exact match without a pdf as not found`() = runTest {
        val provider = FixtureProvider(
            id = "openalex",
            identifierTypes = setOf(IdentifierType.DOI),
            result = RemotePaper(
                providerId = "openalex",
                providerRecordId = "W3",
                title = "Paper",
                identifiers = setOf(PaperIdentifier(IdentifierType.DOI, "10.1000/example")),
                manifestations = listOf(RemoteManifestation(type = ManifestationType.OTHER, landingPageUrl = "https://example.org/x")),
            ),
        )

        assertEquals(
            OpenAccessPdfLookup.NotFound,
            ReadableManifestationResolver(MutableProviderManager(listOf(provider))).find(doiPaper()),
        )
    }

    @Test
    fun `find maps typed provider failures without inventing a pdf`() = runTest {
        val cases = mapOf(
            ProviderException.RateLimited(null) to OpenAccessPdfFailure.RATE_LIMITED,
            ProviderException.Unavailable(IOException("no route to host")) to OpenAccessPdfFailure.OFFLINE,
            ProviderException.Unavailable(null) to OpenAccessPdfFailure.UNAVAILABLE,
            ProviderException.InvalidResponse(null) to OpenAccessPdfFailure.INVALID,
        )
        for ((error, expected) in cases) {
            val provider = FixtureProvider(id = "openalex", identifierTypes = setOf(IdentifierType.DOI), failure = error)

            assertEquals(
                error.toString(),
                OpenAccessPdfLookup.Failed(expected),
                ReadableManifestationResolver(MutableProviderManager(listOf(provider))).find(doiPaper()),
            )
        }
    }

    private fun doiPaper() = RemotePaper(
        providerId = "semanticscholar",
        providerRecordId = "s2-7",
        title = "Paper",
        identifiers = setOf(PaperIdentifier(IdentifierType.DOI, "10.1000/example")),
    )

    private class FixtureProvider(
        id: String,
        private val roles: Set<ProviderRole> = setOf(ProviderRole.CONTENT_SOURCE),
        private val capabilities: Set<ProviderCapability> = setOf(ProviderCapability.DISCOVERY),
        identifierTypes: Set<IdentifierType>,
        val result: RemotePaper? = null,
        private val failure: Throwable? = null,
    ) : PaperProvider {
        override val descriptor = ProviderDescriptor(
            id = id,
            displayName = id,
            minimumRequestIntervalMillis = 0,
            roles = roles,
            capabilities = capabilities,
            identifierLookupTypes = identifierTypes,
        )
        var lastQuery: PaperSearchQuery? = null
        var getCalls: Int = 0

        override suspend fun search(query: PaperSearchQuery): ProviderPage {
            lastQuery = query
            failure?.let { throw it }
            return ProviderPage(listOfNotNull(result))
        }

        override suspend fun get(recordId: String): RemotePaper? {
            getCalls++
            failure?.let { throw it }
            return result
        }
    }
}
