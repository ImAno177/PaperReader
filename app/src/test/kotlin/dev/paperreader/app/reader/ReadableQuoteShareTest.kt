package dev.paperreader.app.reader

import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.PaperIdentifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadableQuoteShareTest {
    private val etAl = "et al."
    private val arxiv = PaperIdentifier(IdentifierType.ARXIV, "1706.03762")
    private val doi = PaperIdentifier(IdentifierType.DOI, "10.1000/xyz123")

    @Test
    fun `quote alone has no citation lines when no metadata is known`() {
        val text = readableQuoteShareText(
            quote = "Attention is all you need.",
            citation = ReadableQuoteCitation(title = null, authors = emptyList(), year = null, link = null),
            etAl = etAl,
        )

        assertEquals("\u201CAttention is all you need.\u201D", text)
    }

    @Test
    fun `missing title keeps authors year and link`() {
        val text = readableQuoteShareText(
            quote = "A quote",
            citation = ReadableQuoteCitation(
                title = null,
                authors = listOf("Ada Lovelace", "Alan Turing"),
                year = 2024,
                link = "https://arxiv.org/abs/1706.03762",
            ),
            etAl = etAl,
        )

        assertEquals(
            "\u201CA quote\u201D\n\u2014 Ada Lovelace, Alan Turing (2024)\nhttps://arxiv.org/abs/1706.03762",
            text,
        )
    }

    @Test
    fun `missing authors and year keeps title and link`() {
        val text = readableQuoteShareText(
            quote = "A quote",
            citation = ReadableQuoteCitation(
                title = "Attention Is All You Need",
                authors = emptyList(),
                year = null,
                link = "https://doi.org/10.1000/xyz123",
            ),
            etAl = etAl,
        )

        assertEquals(
            "\u201CA quote\u201D\n\u2014 Attention Is All You Need\nhttps://doi.org/10.1000/xyz123",
            text,
        )
    }

    @Test
    fun `year alone is shown in parentheses and missing link adds no line`() {
        val text = readableQuoteShareText(
            quote = "A quote",
            citation = ReadableQuoteCitation(title = "Title", authors = emptyList(), year = 1999, link = null),
            etAl = etAl,
        )

        assertEquals("\u201CA quote\u201D\n\u2014 (1999). Title", text)
    }

    @Test
    fun `more than three authors list the first three followed by et al`() {
        val text = readableQuoteShareText(
            quote = "A quote",
            citation = ReadableQuoteCitation(
                title = "Title",
                authors = listOf("A One", "B Two", "C Three", "D Four", "E Five"),
                year = 2020,
                link = null,
            ),
            etAl = etAl,
        )

        assertEquals("\u201CA quote\u201D\n\u2014 A One, B Two, C Three et al. (2020). Title", text)
    }

    @Test
    fun `exactly three authors are listed without et al`() {
        val text = readableQuoteShareText(
            quote = "A quote",
            citation = ReadableQuoteCitation(
                title = null,
                authors = listOf("A One", "B Two", "C Three"),
                year = null,
                link = null,
            ),
            etAl = etAl,
        )

        assertEquals("\u201CA quote\u201D\n\u2014 A One, B Two, C Three", text)
    }

    @Test
    fun `long quote is capped at two thousand characters including the ellipsis`() {
        val quote = "word ".repeat(600)
        val text = readableQuoteShareText(
            quote = quote,
            citation = ReadableQuoteCitation(title = null, authors = emptyList(), year = null, link = null),
            etAl = etAl,
        )!!

        val body = text.removePrefix("\u201C").removeSuffix("\u201D")
        assertEquals(READABLE_QUOTE_SHARE_MAX_CHARS, body.length)
        assertTrue(body.endsWith("word\u2026"))
    }

    @Test
    fun `cap does not split a surrogate pair`() {
        val quote = "a".repeat(READABLE_QUOTE_SHARE_MAX_CHARS - 2) + "\uD83D\uDE00\uD83D\uDE00"
        val text = readableQuoteShareText(
            quote = quote,
            citation = ReadableQuoteCitation(title = null, authors = emptyList(), year = null, link = null),
            etAl = etAl,
        )!!

        val body = text.removePrefix("\u201C").removeSuffix("\u201D")
        assertTrue(body.length <= READABLE_QUOTE_SHARE_MAX_CHARS)
        assertTrue(body.endsWith("\u2026"))
        assertTrue(!body.dropLast(1).last().isHighSurrogate())
    }

    @Test
    fun `whitespace and newlines in the quote and metadata are collapsed`() {
        val text = readableQuoteShareText(
            quote = "  first line\n\n second\tline  ",
            citation = ReadableQuoteCitation(
                title = "Two\nline\ttitle ",
                authors = listOf(" Ada\nLovelace "),
                year = null,
                link = null,
            ),
            etAl = etAl,
        )

        assertEquals("\u201Cfirst line second line\u201D\n\u2014 Ada Lovelace. Two line title", text)
    }

    @Test
    fun `non-ASCII quote and metadata are kept intact`() {
        val text = readableQuoteShareText(
            quote = "Caf\u00E9 \u6570\u5B66 \u03B1\u03B2\u03B3",
            citation = ReadableQuoteCitation(
                title = "\u00DCber Gr\u00F6\u00DFe",
                authors = listOf("Jos\u00E9 Garc\u00EDa"),
                year = 2021,
                link = null,
            ),
            etAl = etAl,
        )

        assertEquals(
            "\u201CCaf\u00E9 \u6570\u5B66 \u03B1\u03B2\u03B3\u201D\n\u2014 Jos\u00E9 Garc\u00EDa (2021). \u00DCber Gr\u00F6\u00DFe",
            text,
        )
    }

    @Test
    fun `blank quote produces no share text`() {
        val text = readableQuoteShareText(
            quote = " \n\t ",
            citation = ReadableQuoteCitation(title = "Title", authors = emptyList(), year = null, link = null),
            etAl = etAl,
        )

        assertNull(text)
    }

    @Test
    fun `doi link is preferred over arxiv link`() {
        assertEquals("https://doi.org/10.1000/xyz123", readablePaperCanonicalLink(setOf(arxiv, doi)))
    }

    @Test
    fun `arxiv link is used when no doi is known`() {
        assertEquals("https://arxiv.org/abs/1706.03762", readablePaperCanonicalLink(setOf(arxiv)))
    }

    @Test
    fun `no link is produced without a doi or arxiv identifier`() {
        assertNull(readablePaperCanonicalLink(emptySet()))
    }

    @Test
    fun `citation without a paper record falls back to the document title only`() {
        val citation = readableQuoteCitation(work = null, documentTitle = "Document title")

        assertEquals(
            ReadableQuoteCitation(title = "Document title", authors = emptyList(), year = null, link = null),
            citation,
        )
    }
}
