package dev.paperreader.logic.domain.identity

import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.PaperIdentifier

data class PaperReferenceQuery(
    val identifier: PaperIdentifier,
    val query: String,
)

object PaperReferenceParser {
    private const val DOI_RESOLVER = "https://doi.org/"
    private const val MAX_SHARED_TEXT_LENGTH = 16_384
    private const val SENTENCE_PUNCTUATION = ".,;:!?\"'\u2019\u201D\u00BB\u2026"
    private const val OPENING_BRACKETS = "([{<"
    private const val CLOSING_BRACKETS = ")]}>"
    private val supportedUrlPattern = Regex(
        """https?://(?:(?:www\.)?arxiv\.org/(?:abs|html|pdf)/|(?:dx\.)?doi\.org/)\S+""",
        RegexOption.IGNORE_CASE,
    ).toPattern()

    fun parseSharedText(raw: String): PaperReferenceQuery? {
        val text = raw.trim()
        if (text.isEmpty() || text.length > MAX_SHARED_TEXT_LENGTH) return null

        text.trailingDoiUrl()?.let { return it }
        val urls = supportedUrlPattern.matcher(text)
        if (!urls.find()) return parseExact(text)
        if (urls.start() == 0 && urls.end() == text.length) {
            return parseExact(text.withoutTrailingPunctuation())
        }

        var reference = if (text.mayBeIdentifierContainingUrl()) parseExact(text) else null
        do {
            val found = parseExact(text.substring(urls.start(), urls.end()).withoutTrailingPunctuation()) ?: continue
            if (reference != null && reference != found) return null
            reference = found
        } while (urls.find())
        return reference
    }

    private fun String.trailingDoiUrl(): PaperReferenceQuery? {
        val start = indexOf(':') - "https".length
        if (start < 0 || !startsWith(DOI_RESOLVER, start)) return null
        if (start != 0 && mayBeIdentifierContainingUrl()) return null
        val path = start + DOI_RESOLVER.length
        if (!startsWith("10.", path)) return null
        for (index in path until length) {
            val char = this[index]
            if (char !in '!'..'~' || char == '?' || char == '#' || char == '%') return null
        }
        return parseExact(withoutTrailingPunctuation(path))
    }

    private fun String.mayBeIdentifierContainingUrl(): Boolean =
        startsWith("10.") || startsWith("doi:", ignoreCase = true) || startsWith("arxiv:", ignoreCase = true) ||
            startsWith("http", ignoreCase = true) || '%' in this || '?' in this || '#' in this

    private fun String.withoutTrailingPunctuation(start: Int = 0): String {
        var end = length
        var excess: IntArray? = null
        while (end > start) {
            val last = this[end - 1]
            val pair = CLOSING_BRACKETS.indexOf(last)
            if (pair < 0) {
                if (last !in SENTENCE_PUNCTUATION) break
            } else {
                if (excess == null) excess = excessClosingBrackets(start)
                if (excess[pair] <= 0) break
                excess[pair]--
            }
            end--
        }
        return substring(start, end)
    }

    private fun String.excessClosingBrackets(start: Int): IntArray {
        val excess = IntArray(CLOSING_BRACKETS.length)
        for (index in start until length) {
            val char = this[index]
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
