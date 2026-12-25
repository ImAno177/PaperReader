package dev.paperreader.logic.domain.identity

import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.PaperIdentifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class IdentifierNormalizerTest {
    @Test
    fun `normalizes DOI labels URLs case and escaped data`() {
        assertEquals("10.1000/xyz+abc", IdentifierNormalizer.doi(" DOI:10.1000/XYZ+ABC "))
        assertEquals(
            "10.1038/s41586-020-2649-2",
            IdentifierNormalizer.doi("https://doi.org/10.1038%2Fs41586-020-2649-2"),
        )
        assertEquals(
            "10.1000/xyz",
            IdentifierNormalizer.doi("DOI: https://dx.doi.org/10.1000/XYZ?query#part"),
        )
        assertEquals(
            "10.1000/xyz?literal",
            IdentifierNormalizer.doi("10.1000/XYZ?literal"),
        )
        assertEquals(
            "10.1000/xyz?literal#part",
            IdentifierNormalizer.doi("10.1000%2FXYZ?literal#part"),
        )
        assertEquals(
            "10.1000/xyz",
            IdentifierNormalizer.doi("https://doi.org/10.1000/XYZ?utm_source=share#details"),
        )
    }

    @Test
    fun `rejects values that are not DOI`() {
        assertThrows(IllegalArgumentException::class.java) {
            IdentifierNormalizer.doi("https://example.org/not-a-doi")
        }
    }

    @Test
    fun `normalizes modern and legacy arxiv IDs while retaining version separately`() {
        assertEquals(
            NormalizedArxivId("2401.12345", 3),
            IdentifierNormalizer.arxiv("https://arxiv.org/pdf/2401.12345v3.pdf"),
        )
        assertEquals(
            NormalizedArxivId("hep-th/9901001", 2),
            IdentifierNormalizer.arxiv("arXiv:hep-th/9901001v2"),
        )
        assertEquals(
            NormalizedArxivId("1706.03762", 7),
            IdentifierNormalizer.arxiv("https://arxiv.org/html/1706.03762v7"),
        )
    }

    @Test
    fun `arxiv versions resolve to one work but unrelated titles do not fuzzy merge`() {
        val first = setOf(PaperIdentifier(IdentifierType.ARXIV, "2401.12345v1"))
        val revision = setOf(PaperIdentifier(IdentifierType.ARXIV, "2401.12345v4"))
        val titleOnly = emptySet<PaperIdentifier>()

        assertTrue(IdentityResolver.hasExactMatch(first, revision))
        assertFalse(IdentityResolver.hasExactMatch(first, titleOnly))
    }

    @Test
    fun `provider IDs only match within the same authority`() {
        val semanticScholar = setOf(PaperIdentifier(IdentifierType.PROVIDER, "s2-123", "SemanticScholar"))
        val anotherSemanticScholar = setOf(PaperIdentifier(IdentifierType.PROVIDER, "s2-123", "semanticscholar"))
        val otherAuthority = setOf(PaperIdentifier(IdentifierType.PROVIDER, "s2-123", "semantic-scholar"))

        assertTrue(IdentityResolver.hasExactMatch(semanticScholar, anotherSemanticScholar))
        assertFalse(IdentityResolver.hasExactMatch(semanticScholar, otherAuthority))
    }

    @Test
    fun `shared paper references preserve exact provider queries`() {
        assertEquals(
            PaperReferenceQuery(
                identifier = PaperIdentifier(IdentifierType.ARXIV, "2501.04510"),
                query = "2501.04510v2",
            ),
            PaperReferenceParser.parseSharedText("https://arxiv.org/abs/2501.04510v2"),
        )
        assertEquals(
            PaperReferenceQuery(
                identifier = PaperIdentifier(IdentifierType.DOI, "10.1038/s41586-020-2649-2"),
                query = "10.1038/s41586-020-2649-2",
            ),
            PaperReferenceParser.parseSharedText("DOI: 10.1038/S41586-020-2649-2"),
        )
    }

    @Test
    fun `shared text extracts one supported URL without treating prose as a query`() {
        assertEquals(
            "2501.04510",
            PaperReferenceParser.parseSharedText(
                "A paper worth reading\nhttps://arxiv.org/pdf/2501.04510.pdf",
            )?.query,
        )
        assertEquals(
            "10.1000/xyz+abc",
            PaperReferenceParser.parseSharedText(
                "Read this: https://doi.org/10.1000/XYZ+ABC",
            )?.query,
        )
        assertEquals(null, PaperReferenceParser.parseSharedText("A paper worth reading"))
    }

    @Test
    fun `shared URL ignores surrounding punctuation and keeps balanced DOI brackets`() {
        mapOf(
            "See https://arxiv.org/abs/2501.04510." to "2501.04510",
            "Read this (https://arxiv.org/abs/2501.04510v2), please" to "2501.04510v2",
            "<https://arxiv.org/pdf/2501.04510.pdf>" to "2501.04510",
            "https://doi.org/10.1000/xyz." to "10.1000/xyz",
            "(https://doi.org/10.1016/S0140-6736(05)67889-0)." to "10.1016/s0140-6736(05)67889-0",
            "https://doi.org/10.1016/0021(05)" to "10.1016/0021(05)",
        ).forEach { (text, query) ->
            assertEquals(text, query, PaperReferenceParser.parseSharedText(text)?.query)
        }
    }

    @Test
    fun `ambiguous or oversized shared text is rejected`() {
        assertEquals(
            null,
            PaperReferenceParser.parseSharedText(
                "https://arxiv.org/abs/2501.04510 https://arxiv.org/abs/2401.12345",
            ),
        )
        assertEquals(null, PaperReferenceParser.parseSharedText("x".repeat(16_385)))
    }
}
