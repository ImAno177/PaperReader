package dev.paperreader.logic.domain.identity

import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.PaperIdentifier
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

data class NormalizedArxivId(
    val baseId: String,
    val version: Int?,
) {
    val versionedId: String = version?.let { "${baseId}v$it" } ?: baseId
}

object IdentifierNormalizer {
    private val doiLabel = Regex("^doi:\\s*", RegexOption.IGNORE_CASE)
    private val arxivLabel = Regex("^arxiv:\\s*", RegexOption.IGNORE_CASE)
    private val arxivUrl = Regex("^https?://(?:www\\.)?arxiv\\.org/(?:abs|html|pdf)/", RegexOption.IGNORE_CASE)
    private const val PDF_SUFFIX = ".pdf"
    private val doiPattern = Regex("^10\\.\\d{4,9}/\\S+$", RegexOption.IGNORE_CASE)
    private val doiResolverPrefix = Regex("^https?://(?:dx\\.)?doi\\.org/", RegexOption.IGNORE_CASE)
    private val modernArxivPattern = Regex("^(\\d{4}\\.\\d{4,5})(?:v(\\d+))?$", RegexOption.IGNORE_CASE)
    private val legacyArxivPattern =
        Regex("^([a-z][a-z0-9.-]*/\\d{7})(?:v(\\d+))?$", RegexOption.IGNORE_CASE)

    fun doi(raw: String): String = requireNotNull(parseDoi(raw)) { "Invalid DOI: $raw" }

    internal fun doiOrNull(raw: String): String? = runCatching { parseDoi(raw) }.getOrNull()

    private fun parseDoi(raw: String): String? {
        var candidate = raw.trim()
        if (!candidate.startsWith("10.")) {
            candidate = candidate.replace(doiLabel, "")
            doiResolverPrefix.find(candidate)?.let { prefix ->
                candidate = candidate.drop(prefix.value.length).substringBefore('?').substringBefore('#')
            }
        }
        candidate = decodePercentEscapes(candidate).trim().lowercase()
        return candidate.takeIf { it.isDoi() }
    }

    private fun String.isDoi(): Boolean {
        if (!startsWith("10.")) return false
        var slash = 3
        while (slash < length && this[slash] in '0'..'9') slash++
        if (slash >= lastIndex) return false
        if (this[slash].code > 127) return doiPattern.matches(this)
        if (this[slash] != '/' || slash - 3 !in 4..9) return false
        for (index in slash + 1 until length) {
            if (this[index] !in '!'..'~') return doiPattern.matches(this)
        }
        return true
    }

    fun arxiv(raw: String): NormalizedArxivId = requireNotNull(parseArxiv(raw)) { "Invalid arXiv ID: $raw" }

    internal fun arxivOrNull(raw: String): NormalizedArxivId? = runCatching { parseArxiv(raw) }.getOrNull()

    private fun parseArxiv(raw: String): NormalizedArxivId? {
        var candidate = raw.trim().substringBefore('?').substringBefore('#')
        if (candidate.isNotEmpty() && !candidate.first().isDigit()) {
            candidate = candidate.replace(arxivLabel, "")
            arxivUrl.find(candidate)?.let { prefix ->
                candidate = decodePercentEscapes(candidate.drop(prefix.value.length))
            }
        }
        if (candidate.endsWith(PDF_SUFFIX, ignoreCase = true)) candidate = candidate.dropLast(PDF_SUFFIX.length)

        candidate.modernAsciiArxivId()?.let { return it }
        val match = modernArxivPattern.matchEntire(candidate)
            ?: legacyArxivPattern.matchEntire(candidate)
            ?: return null
        return NormalizedArxivId(
            baseId = match.groupValues[1].lowercase(),
            version = match.groupValues[2].takeIf(String::isNotEmpty)?.toInt(),
        )
    }

    private fun String.modernAsciiArxivId(): NormalizedArxivId? {
        if (length < 9 || this[4] != '.') return null
        val baseLength = if (length > 9 && this[9] in '0'..'9') 10 else 9
        for (index in 0 until baseLength) {
            if (index != 4 && this[index] !in '0'..'9') return null
        }
        if (length == baseLength) return NormalizedArxivId(this, null)
        if (lastIndex == baseLength || (this[baseLength] != 'v' && this[baseLength] != 'V')) return null
        for (index in baseLength + 1 until length) {
            if (this[index] !in '0'..'9') return null
        }
        return NormalizedArxivId(substring(0, baseLength), substring(baseLength + 1).toInt())
    }

    fun canonical(identifier: PaperIdentifier): PaperIdentifier = when (identifier.type) {
        IdentifierType.DOI -> identifier.copy(value = doi(identifier.value))
        IdentifierType.ARXIV -> identifier.copy(value = arxiv(identifier.value).baseId)
        IdentifierType.PMID,
        IdentifierType.PMCID,
        -> identifier.copy(value = identifier.value.trim().uppercase())
        IdentifierType.PROVIDER -> identifier.copy(
            value = identifier.value.trim(),
            authority = identifier.authority?.trim()?.lowercase(),
        )
    }

    private fun decodePercentEscapes(value: String): String {
        if ('%' !in value) return value
        return URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8.name())
    }
}

object IdentityResolver {
    private val keyPrefixes = IdentifierType.entries.map { "${it.name.lowercase()}:" }

    fun exactKeys(identifiers: Iterable<PaperIdentifier>): Set<String> =
        identifiers.mapTo(linkedSetOf(), ::exactKey)

    internal fun exactKey(raw: PaperIdentifier): String {
        val identifier = IdentifierNormalizer.canonical(raw)
        return when (identifier.type) {
            IdentifierType.PROVIDER ->
                "provider:${identifier.authority}:${identifier.value}"
            else -> keyPrefixes[identifier.type.ordinal] + identifier.value
        }
    }

    fun hasExactMatch(
        first: Iterable<PaperIdentifier>,
        second: Iterable<PaperIdentifier>,
    ): Boolean = exactKeys(first).intersect(exactKeys(second)).isNotEmpty()
}
