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
    private val CLOSING_BRACKETS = mapOf(')' to '(', ']' to '[', '}' to '{', '>' to '<')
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
        while (end > 0) {
            val last = this[end - 1]
            val opener = CLOSING_BRACKETS[last]
            val removable = if (opener == null) {
                last in SENTENCE_PUNCTUATION
            } else {
                val url = substring(0, end)
                url.count { it == last } > url.count { it == opener }
            }
            if (!removable) break
            end--
        }
        return substring(0, end)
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
