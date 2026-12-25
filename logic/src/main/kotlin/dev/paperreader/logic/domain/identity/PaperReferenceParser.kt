package dev.paperreader.logic.domain.identity

import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.PaperIdentifier

data class PaperReferenceQuery(
    val identifier: PaperIdentifier,
    val query: String,
)

object PaperReferenceParser {
    private const val MAX_SHARED_TEXT_LENGTH = 16_384
    private const val SENTENCE_PUNCTUATION = ".,;:!?\"'\u2019\u201D\u00BB\u2026"
    private const val OPENING_BRACKETS = "([{<"
    private const val CLOSING_BRACKETS = ")]}>"
    private val supportedUrlPattern = Regex(
        """https?://(?:(?:www\.)?arxiv\.org/(?:abs|html|pdf)/|(?:dx\.)?doi\.org/)\S+""",
        RegexOption.IGNORE_CASE,
    )

    fun parseSharedText(raw: String): PaperReferenceQuery? {
        val text = raw.trim()
        if (text.isEmpty() || text.length > MAX_SHARED_TEXT_LENGTH) return null

        val references = buildList {
            if (!supportedUrlPattern.matches(text)) parseExact(text)?.let(::add)
            supportedUrlPattern.findAll(text).forEach { match ->
                parseExact(match.value.withoutTrailingPunctuation())?.let(::add)
            }
        }.distinctBy { reference ->
            "${reference.identifier.type}:${reference.query}"
        }

        return references.singleOrNull()
    }

    private fun String.withoutTrailingPunctuation(): String {
        var end = length
        var excess: IntArray? = null
        while (end > 0) {
            val last = this[end - 1]
            val pair = CLOSING_BRACKETS.indexOf(last)
            if (pair < 0) {
                if (last !in SENTENCE_PUNCTUATION) break
            } else {
                if (excess == null) excess = excessClosingBrackets()
                if (excess[pair] <= 0) break
                excess[pair]--
            }
            end--
        }
        return substring(0, end)
    }

    private fun String.excessClosingBrackets(): IntArray {
        val excess = IntArray(CLOSING_BRACKETS.length)
        for (char in this) {
            val closing = CLOSING_BRACKETS.indexOf(char)
            if (closing >= 0) excess[closing]++
            val opening = OPENING_BRACKETS.indexOf(char)
            if (opening >= 0) excess[opening]--
        }
        return excess
    }

    private fun parseExact(raw: String): PaperReferenceQuery? {
        runCatching { IdentifierNormalizer.doi(raw) }.getOrNull()?.let { doi ->
            return PaperReferenceQuery(
                identifier = PaperIdentifier(IdentifierType.DOI, doi),
                query = doi,
            )
        }
        runCatching { IdentifierNormalizer.arxiv(raw) }.getOrNull()?.let { arxiv ->
            return PaperReferenceQuery(
                identifier = PaperIdentifier(IdentifierType.ARXIV, arxiv.baseId),
                query = arxiv.versionedId,
            )
        }
        return null
    }
}
