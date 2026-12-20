package dev.paperreader.app.reader

import android.app.Activity
import android.content.Intent
import dev.paperreader.app.R
import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.PaperIdentifier
import dev.paperreader.logic.domain.PaperWork

internal const val READABLE_QUOTE_SHARE_MAX_CHARS = 2_000
private const val QUOTE_SHARE_AUTHOR_LIMIT = 3
private const val QUOTE_SHARE_ELLIPSIS = "\u2026"
private val WHITESPACE_RUN = Regex("\\s+")

internal data class ReadableQuoteCitation(
    val title: String?,
    val authors: List<String>,
    val year: Int?,
    val link: String?,
)

internal fun readableQuoteCitation(work: PaperWork?, documentTitle: String): ReadableQuoteCitation =
    ReadableQuoteCitation(
        title = work?.title ?: documentTitle,
        authors = work?.authors?.map { it.displayName }.orEmpty(),
        year = work?.let { it.publicationYear ?: it.publishedDate?.year },
        link = work?.identifiers?.let(::readablePaperCanonicalLink),
    )

internal fun readablePaperCanonicalLink(identifiers: Set<PaperIdentifier>): String? {
    identifiers.firstOrNull { it.type == IdentifierType.DOI }?.let { return "https://doi.org/${it.value}" }
    return identifiers.firstOrNull { it.type == IdentifierType.ARXIV }
        ?.let { "https://arxiv.org/abs/${it.value}" }
}

internal fun readableQuoteShareText(
    quote: String,
    citation: ReadableQuoteCitation,
    etAl: String,
): String? {
    val normalizedQuote = collapseQuoteWhitespace(quote)
    if (normalizedQuote.isEmpty()) return null
    val authors = citation.authors.map(::collapseQuoteWhitespace).filter { it.isNotEmpty() }
    val authorsText = when {
        authors.isEmpty() -> null
        authors.size > QUOTE_SHARE_AUTHOR_LIMIT ->
            authors.take(QUOTE_SHARE_AUTHOR_LIMIT).joinToString(", ") + " " + etAl
        else -> authors.joinToString(", ")
    }
    val year = citation.year?.takeIf { it in 1..9999 }
    val authorsAndYear = when {
        authorsText != null && year != null -> "$authorsText ($year)"
        authorsText != null -> authorsText
        year != null -> "($year)"
        else -> null
    }
    val title = citation.title?.let(::collapseQuoteWhitespace)?.takeIf { it.isNotEmpty() }
    val credit = listOfNotNull(authorsAndYear, title).joinToString(". ")
    val link = citation.link?.trim()?.takeIf { it.isNotEmpty() }
    return listOfNotNull(
        "\u201C${capQuote(normalizedQuote)}\u201D",
        credit.takeIf { it.isNotEmpty() }?.let { "\u2014 $it" },
        link,
    ).joinToString("\n")
}

internal fun Activity.startReadableQuoteShare(text: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, text)
    startActivity(Intent.createChooser(send, getString(R.string.readable_reader_context_share_quote)))
}

private fun collapseQuoteWhitespace(text: String): String =
    text.trim().replace(WHITESPACE_RUN, " ")

private fun capQuote(text: String): String {
    if (text.length <= READABLE_QUOTE_SHARE_MAX_CHARS) return text
    var cut = READABLE_QUOTE_SHARE_MAX_CHARS - QUOTE_SHARE_ELLIPSIS.length
    if (text[cut - 1].isHighSurrogate()) cut -= 1
    return text.substring(0, cut).trimEnd() + QUOTE_SHARE_ELLIPSIS
}
