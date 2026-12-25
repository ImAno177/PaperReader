package dev.paperreader.logic.usecase

import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.PaperIdentifier
import dev.paperreader.logic.domain.identity.IdentifierNormalizer
import dev.paperreader.logic.domain.identity.IdentityResolver
import dev.paperreader.logic.provider.RemotePaper
import java.text.Normalizer
import java.time.LocalDate

object SearchResultRanker {
    private val mainTitleSeparator = Regex("(?::|\\s[-–—]\\s)")
    private val marks = Regex("\\p{M}+")
    private val separators = Regex("[^\\p{L}\\p{N}]+")
    private val pmidPattern = Regex("(?i)^pmid:\\s*(\\d+)$")
    private val pmcidPattern = Regex("(?i)^(?:pmcid:\\s*)?(PMC\\d+)$")
    private val providerPattern = Regex("(?i)^([a-z0-9][a-z0-9._-]*):(.+)$")

    fun rank(query: String, clusters: List<SearchResultCluster>): List<SearchResultCluster> {
        if (clusters.size < 2) return clusters.toList()
        val normalizedQuery = query.normalizedSearchText()
        val queryTokens = QueryTokens(normalizedQuery)
        val exactKeys = query.exactIdentifierKeys()

        class RankedCluster(val cluster: SearchResultCluster) {
            val exactIdentifier = exactKeys.isNotEmpty() && cluster.records.any { record ->
                IdentityResolver.exactKeys(record.identifiers).any(exactKeys::contains)
            }
            val titles = cluster.records.map { it.title.normalizedSearchText() }
            val exactTitle = normalizedQuery in titles
            val phraseTier = if (queryTokens.size < 2) 0 else cluster.records.indices.maxOf { index ->
                cluster.records[index].titlePhraseTier(titles[index], normalizedQuery)
            }
            val score by lazy(LazyThreadSafetyMode.NONE) {
                cluster.records.indices.maxOf { index ->
                    cluster.records[index].textualScore(titles[index], normalizedQuery, queryTokens)
                }
            }
            val citations = cluster.records.maxOf { record ->
                record.citationMetrics?.takeIf { it.sourceId == "semanticscholar" }?.count ?: 0
            }
            val published = cluster.records.maxOf { record ->
                val sortOnlyYearStart = record.publicationYear?.let { LocalDate.of(it, 1, 1) }
                record.publishedDate ?: sortOnlyYearStart ?: LocalDate.MIN
            }
            val stableKey by lazy(LazyThreadSafetyMode.NONE) {
                cluster.records
                    .map { "${it.providerId.lowercase()}:${it.providerRecordId.lowercase()}" }
                    .sorted()
                    .joinToString("|")
            }
        }

        val ranked = clusters.mapTo(ArrayList(clusters.size), ::RankedCluster)
        ranked.sortWith(
            compareByDescending<RankedCluster> { it.exactIdentifier }
                .thenByDescending { it.exactTitle }
                .thenByDescending { it.phraseTier }
                .thenByDescending { it.score }
                .thenByDescending { it.citations }
                .thenByDescending { it.published }
                .thenBy { it.stableKey },
        )
        return ranked.map { it.cluster }
    }

    private fun RemotePaper.titlePhraseTier(titleText: String, normalizedQuery: String): Int {
        val mainTitleText = mainTitleSeparator.find(title)?.let {
            title.substring(0, it.range.first).normalizedSearchText()
        } ?: titleText
        return when {
            mainTitleText == normalizedQuery -> 3
            titleText.startsWith("$normalizedQuery ") -> 2
            titleText.endsWith(" $normalizedQuery") || titleText.contains(" $normalizedQuery ") -> 1
            else -> 0
        }
    }

    private fun RemotePaper.textualScore(
        titleText: String,
        normalizedQuery: String,
        queryTokens: QueryTokens,
    ): Int {
        if (queryTokens.size == 0) return 0
        return queryTokens.coverage(titleText, 7_500, normalized = true) +
            queryTokens.coverage(abstractText.orEmpty(), 2_000) +
            queryTokens.coverage(authors.joinToString(" ") { it.displayName }, 500) +
            if (titleText.contains(normalizedQuery)) 1_000 else 0
    }

    private class QueryTokens(query: String) {
        private val words = query.split(' ').filter(String::isNotEmpty).toSet()
        private val lengths = words.mapTo(HashSet(), String::length)
        val size = words.size

        fun coverage(text: String, weight: Int, normalized: Boolean = false): Int {
            if (text.isEmpty()) return 0
            val matches = HashSet<String>()
            var start = 0
            for (end in 0..text.length) {
                val char = if (end == text.length) ' ' else text[end]
                when {
                    normalized && char != ' ' -> continue
                    char.code > 127 -> return coverage(text.normalizedSearchText(), weight, normalized = true)
                    char.isLetterOrDigit() -> continue
                }
                if (end - start in lengths) {
                    val word = text.substring(start, end)
                    val key = if (normalized) word else word.lowercase()
                    if (key in words && matches.add(key) && matches.size == size) return weight
                }
                start = end + 1
            }
            return matches.size * weight / size
        }
    }

    private fun String.exactIdentifierKeys(): Set<String> = buildSet {
        runCatching { IdentifierNormalizer.doi(this@exactIdentifierKeys) }
            .getOrNull()
            ?.let { add(IdentityResolver.exactKey(PaperIdentifier(IdentifierType.DOI, it))) }
        runCatching { IdentifierNormalizer.arxiv(this@exactIdentifierKeys).baseId }
            .getOrNull()
            ?.let { add(IdentityResolver.exactKey(PaperIdentifier(IdentifierType.ARXIV, it))) }
        pmidPattern.matchEntire(trim())?.groupValues?.get(1)?.let { value ->
            add(IdentityResolver.exactKey(PaperIdentifier(IdentifierType.PMID, value)))
        }
        pmcidPattern.matchEntire(trim())?.groupValues?.get(1)?.let { value ->
            add(IdentityResolver.exactKey(PaperIdentifier(IdentifierType.PMCID, value)))
        }
        providerPattern.matchEntire(trim())?.let { match ->
            val authority = match.groupValues[1].lowercase()
            if (authority !in setOf("doi", "arxiv", "pmid", "pmcid")) {
                add(
                    IdentityResolver.exactKey(
                        PaperIdentifier(IdentifierType.PROVIDER, match.groupValues[2].trim(), authority),
                    ),
                )
            }
        }
    }

    private fun String.normalizedSearchText(): String {
        val text = Normalizer.normalize(this, Normalizer.Form.NFKD).lowercase()
        return buildString(text.length) {
            var i = 0
            var separator = false
            while (i < text.length) {
                val cp = text.codePointAt(i)
                i += Character.charCount(cp)
                val type = Character.getType(cp)
                when {
                    type == Character.SURROGATE.toInt() -> return text.replace(marks, "").replace(separators, " ").trim()
                    type == Character.NON_SPACING_MARK.toInt() || type == Character.COMBINING_SPACING_MARK.toInt() ||
                        type == Character.ENCLOSING_MARK.toInt() -> continue
                    Character.isLetterOrDigit(cp) || type == Character.LETTER_NUMBER.toInt() ||
                        type == Character.OTHER_NUMBER.toInt() -> {
                        if (separator) append(' ')
                        appendCodePoint(cp)
                        separator = false
                    }
                    else -> separator = isNotEmpty()
                }
            }
        }
    }
}
