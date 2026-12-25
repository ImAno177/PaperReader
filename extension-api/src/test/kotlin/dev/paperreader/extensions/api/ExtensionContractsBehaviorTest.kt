package dev.paperreader.extensions.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ExtensionContractsBehaviorTest {
    @Test
    fun `web URLs from an extension must be http or https with a host`() {
        ExtensionPayloadValidator.requireSafeWebUrl("https://example.org/path")
        ExtensionPayloadValidator.requireSafeWebUrl("HTTP://example.org")
        listOf(
            "file:///tmp/a",
            "https:///missing-host",
            "//example.org/path",
            "not a url",
            "ftp://example.org",
            "https://example.org/%",
            "https://example.org/" + "x".repeat(2_049),
        ).forEach { url -> assertIllegal { ExtensionPayloadValidator.requireSafeWebUrl(url) } }
    }

    @Test
    fun `theme icons accept path data and reject markup`() {
        assertEquals("M0 0L24 24Z", requireValidIconPathData("M0 0L24 24Z".encodeToByteArray()))
        listOf("", "   \n\t", "<svg>", "<svg onload='bad'>").forEach { markup ->
            assertIllegal { requireValidIconPathData(markup.encodeToByteArray()) }
        }
        assertIllegal { requireValidIconPathData(ByteArray(PaperExtensionContract.MAX_ICON_BYTES + 1) { 'M'.code.toByte() }) }
    }

    @Test
    fun `source records reject unsafe links and malformed identifiers`() {
        assertIllegal { SourceManifestation("preprint", pdfUrl = "file:///private/paper.pdf") }
        assertIllegal { SourcePaperRecord("record", "Paper", doi = "null") }
        assertIllegal { SourcePaperRecord("record", "Paper", arxivId = "bad") }
        assertIllegal { SourceSearchRequest("req", "x".repeat(PaperExtensionContract.MAX_QUERY_CHARACTERS + 1), 1) }
        assertIllegal { SourceSearchRequest("req", "q", PaperExtensionContract.MAX_RESULTS_PER_PAGE + 1) }
    }

    @Test
    fun `readable documents reject unsafe sources and malformed hashes`() {
        assertIllegal { SourceReadableAsset(HASH, "file:///private/figure.png", "image/png") }
        assertIllegal { SourceReadableAsset(HASH, "https://example.org/figure", "application/pdf") }
        assertIllegal { readableMetadata(sourceUrl = "file:///private/paper.html") }
        assertIllegal { readableMetadata(documentSha256 = "A".repeat(64)) }
        assertIllegal { readableMetadata(sourceSha256 = "a".repeat(63)) }
    }

    private fun assertIllegal(block: () -> Unit) {
        assertThrows(IllegalArgumentException::class.java, block)
    }

    private fun readableMetadata(
        sourceUrl: String = "https://example.org/paper",
        sourceSha256: String = HASH,
        documentSha256: String = "b".repeat(64),
    ) = SourceReadableDocumentMetadata(
        requestId = "readable:1",
        title = "Readable paper",
        sourceUrl = sourceUrl,
        sourceVersion = "v1",
        license = null,
        sourceSha256 = sourceSha256,
        documentSha256 = documentSha256,
        sections = emptyList(),
        warnings = emptySet(),
        assets = emptyList(),
        contractVersion = LEGACY_READABLE_CONTRACT_VERSION,
    )

    private companion object {
        val HASH = "a".repeat(64)
    }
}
