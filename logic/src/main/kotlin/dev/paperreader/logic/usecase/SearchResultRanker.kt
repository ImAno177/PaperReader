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

    fun rank(query: String, clusters: List<SearchResultCluster>): List<SearchResultCluster> {
        if (clusters.size < 2) return clusters.toList()
        val normalizedQuery = query.normalizedSearchText()
        val queryTokens = normalizedQuery.split(' ').filter(String::isNotEmpty).toSet()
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
                // Orders a year-only record at the start of its year. The date is never shown or stored.
                record.publishedDate ?: record.publicationYear?.let { LocalDate.of(it, 1, 1) } ?: LocalDate.MIN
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
        queryTokens: Set<String>,
    ): Int {
        if (queryTokens.isEmpty()) return 0
        val abstractText = abstractText.orEmpty().normalizedSearchText()
        val authorText = authors.joinToString(" ") { it.displayName }.normalizedSearchText()
        fun coverage(text: String, weight: Int): Int =
            queryTokens.count { token -> text.containsToken(token) } * weight / queryTokens.size

        return coverage(titleText, 7_500) +
            coverage(abstractText, 2_000) +
            coverage(authorText, 500) +
            if (normalizedQuery.isNotEmpty() && titleText.contains(normalizedQuery)) 1_000 else 0
    }

    private fun String.exactIdentifierKeys(): Set<String> = buildSet {
        runCatching { IdentifierNormalizer.doi(this@exactIdentifierKeys) }
            .getOrNull()
            ?.let { add(IdentityResolver.exactKeys(listOf(PaperIdentifier(IdentifierType.DOI, it))).single()) }
        runCatching { IdentifierNormalizer.arxiv(this@exactIdentifierKeys).baseId }
            .getOrNull()
            ?.let { add(IdentityResolver.exactKeys(listOf(PaperIdentifier(IdentifierType.ARXIV, it))).single()) }
        Regex("(?i)^pmid:\\s*(\\d+)$").matchEntire(trim())?.groupValues?.get(1)?.let { value ->
            add(IdentityResolver.exactKeys(listOf(PaperIdentifier(IdentifierType.PMID, value))).single())
        }
        Regex("(?i)^(?:pmcid:\\s*)?(PMC\\d+)$").matchEntire(trim())?.groupValues?.get(1)?.let { value ->
            add(IdentityResolver.exactKeys(listOf(PaperIdentifier(IdentifierType.PMCID, value))).single())
        }
        Regex("(?i)^([a-z0-9][a-z0-9._-]*):(.+)$").matchEntire(trim())?.let { match ->
            val authority = match.groupValues[1].lowercase()
            if (authority !in setOf("doi", "arxiv", "pmid", "pmcid")) {
                add(
                    IdentityResolver.exactKeys(
                        listOf(PaperIdentifier(IdentifierType.PROVIDER, match.groupValues[2].trim(), authority)),
                    ).single(),
                )
            }
        }
    }

    private fun String.normalizedSearchText(): String = Normalizer.normalize(this, Normalizer.Form.NFKD)
        .lowercase()
        .replace(marks, "")
        .replace(separators, " ")
        .trim()

    private fun String.containsToken(token: String): Boolean =
        this == token || startsWith("$token ") || endsWith(" $token") || contains(" $token ")
}
