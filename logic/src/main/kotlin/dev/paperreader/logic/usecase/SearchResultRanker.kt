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
    private val asciiWord = BooleanArray(128) { it.toChar().isLetterOrDigit() }
    private val marks = Regex("\\p{M}+")
    private val separators = Regex("[^\\p{L}\\p{N}]+")
    private val pmidPattern = Regex("(?i)^pmid:\\s*(\\d+)$")
    private val pmcidPattern = Regex("(?i)^(?:pmcid:\\s*)?(PMC\\d+)$")
    private val providerPattern = Regex("(?i)^([a-z0-9][a-z0-9._-]*):(.+)$")

    fun rank(query: String, clusters: List<SearchResultCluster>): List<SearchResultCluster> {
        if (clusters.size < 2) return clusters.toList()
        val normalizedQuery = query.normalizedSearchText()
        val queryTokens = QueryTokens(normalizedQuery)
        val exactKeys = if (query.mayBeIdentifier()) query.exactIdentifierKeys() else emptySet()

        class RankedCluster(val cluster: SearchResultCluster) {
            val exactIdentifier = exactKeys.isNotEmpty() && cluster.records.any { record ->
                var matched = false
                for (identifier in record.identifiers) {
                    if (IdentityResolver.exactKey(identifier) in exactKeys) matched = true
                }
                matched
            }
            val titles = Array(cluster.records.size) { cluster.records[it].title.normalizedSearchText() }
            val exactTitle = normalizedQuery in titles
            val phraseTier = if (queryTokens.size < 2) 0 else cluster.records.indices.maxOf { index ->
                cluster.records[index].titlePhraseTier(titles[index], queryTokens)
            }
            private var cachedScore = -1
            val score: Int
                get() {
                    if (cachedScore < 0) {
                        cachedScore = cluster.records.indices.maxOf { index ->
                            cluster.records[index].textualScore(titles[index], queryTokens)
                        }
                    }
                    return cachedScore
                }
            val citations = cluster.records.maxOf { record ->
                record.citationMetrics?.takeIf { it.sourceId == "semanticscholar" }?.count ?: 0
            }
            val published = cluster.records.maxOf { record ->
                val sortOnlyYearStart = record.publicationYear?.let { LocalDate.of(it, 1, 1) }
                record.publishedDate ?: sortOnlyYearStart ?: LocalDate.MIN
            }
            private var cachedKey: String? = null
            val stableKey: String
                get() = cachedKey ?: cluster.stableKey().also { cachedKey = it }
        }

        val ranked = clusters.mapTo(ArrayList(clusters.size), ::RankedCluster)
        ranked.sortWith(
            compareByDescending<RankedCluster> { it.exactIdentifier }
                .thenByDescending { it.exactTitle }
                .thenByDescending { it.phraseTier }
                .thenComparator { left, right -> right.score.compareTo(left.score) }
                .thenComparator { left, right -> right.citations.compareTo(left.citations) }
                .thenByDescending { it.published }
                .thenBy { it.stableKey },
        )
        return ranked.map { it.cluster }
    }

    private fun SearchResultCluster.stableKey(): String {
        records.singleOrNull()?.let { return it.stableKey() }
        val keys = records.mapTo(ArrayList(records.size)) { it.stableKey() }
        keys.sort()
        return keys.joinToString("|")
    }

    private fun RemotePaper.stableKey() = "${providerId.lowercase()}:${providerRecordId.lowercase()}"

    private fun RemotePaper.titlePhraseTier(titleText: String, tokens: QueryTokens): Int {
        val mainTitleText = if (':' in title || '-' in title || '–' in title || '—' in title) {
            mainTitleSeparator.find(title)?.let { title.substring(0, it.range.first).normalizedSearchText() } ?: titleText
        } else {
            titleText
        }
        return when {
            mainTitleText == tokens.query -> 3
            titleText.startsWith(tokens.prefix) -> 2
            titleText.endsWith(tokens.suffix) || titleText.contains(tokens.infixPhrase) -> 1
            else -> 0
        }
    }

    private fun RemotePaper.textualScore(titleText: String, queryTokens: QueryTokens): Int {
        if (queryTokens.size == 0) return 0
        return queryTokens.coverage(titleText, 7_500, normalized = true) +
            queryTokens.coverage(abstractText.orEmpty(), 2_000) +
            queryTokens.coverage(authorText(), 500) +
            if (titleText.contains(queryTokens.query)) 1_000 else 0
    }

    private fun RemotePaper.authorText(): String = when (authors.size) {
        0 -> ""
        1 -> authors.first().displayName
        else -> buildString(authors.sumOf { it.displayName.length } + authors.size - 1) {
            authors.forEachIndexed { index, author ->
                if (index > 0) append(' ')
                append(author.displayName)
            }
        }
    }

    private class QueryTokens(val query: String) {
        val prefix = "$query "
        val suffix = " $query"
        val infixPhrase = " $query "
        private val words = query.split(' ').filter(String::isNotEmpty).distinct()
            .sortedWith(compareBy(String::length, { it })).toTypedArray()
        val size = words.size
        private val byLength = arrayOfNulls<IntRange>((words.lastOrNull()?.length ?: 0) + 1)
        private val matched = BooleanArray(size)
        private val initial = BooleanArray(asciiWord.size)

        init {
            for ((index, word) in words.withIndex()) {
                val start = word.first()
                if (start.code < initial.size) {
                    initial[start.code] = true
                    initial[start.uppercaseChar().code] = true
                }
                val first = byLength[word.length]?.first ?: index
                byLength[word.length] = first..index
            }
        }

        fun coverage(text: String, weight: Int, normalized: Boolean = false): Int {
            if (text.isEmpty()) return 0
            matched.fill(false)
            if (normalized) return normalizedMatches(text) * weight / size
            var count = 0
            var start = 0
            while (start < text.length) {
                val code = text[start].code
                if (code >= initial.size) {
                    val last = text.indexOfLast { it.code >= initial.size }
                    val boundary = text.indexOf(' ', last)
                    val unicodePart = if (boundary < 0) text else text.substring(0, boundary)
                    matched.fill(false)
                    count = normalizedMatches(unicodePart.normalizedSearchText())
                    if (boundary < 0 || count == size) return count * weight / size
                    start = boundary + 1
                } else if (initial[code] && (start == 0 || !asciiWord[text[start - 1].code])) {
                    var end = start + 1
                    while (end < text.length && text[end].code < asciiWord.size && asciiWord[text[end].code]) end++
                    if (end == text.length || text[end].code < asciiWord.size) {
                        val index = wordIndex(text, start, end, normalized = false)
                        if (index >= 0 && !matched[index]) {
                            matched[index] = true
                            if (++count == size) return weight
                        }
                    }
                    start = end
                } else {
                    start++
                }
            }
            return count * weight / size
        }

        private fun normalizedMatches(text: String): Int {
            var start = 0
            var count = 0
            while (start < text.length) {
                val space = text.indexOf(' ', start)
                val end = if (space < 0) text.length else space
                val index = wordIndex(text, start, end, normalized = true)
                if (index >= 0 && !matched[index]) {
                    matched[index] = true
                    if (++count == size) return count
                }
                start = end + 1
            }
            return count
        }

        private fun wordIndex(text: String, start: Int, end: Int, normalized: Boolean): Int {
            val range = byLength.getOrNull(end - start) ?: return -1
            var low = range.first
            var high = range.last
            if (low != high) {
                val first = if (normalized) text[start] else text[start].lowercaseChar()
                if (first !in words[low][0]..words[high][0]) return -1
            }
            while (low <= high) {
                val mid = (low + high) ushr 1
                val comparison = compareWord(text, start, words[mid], normalized)
                when {
                    comparison < 0 -> high = mid - 1
                    comparison > 0 -> low = mid + 1
                    else -> return mid
                }
            }
            return -1
        }

        private fun compareWord(text: String, start: Int, word: String, normalized: Boolean): Int {
            for (i in word.indices) {
                val char = text[start + i]
                val diff = (if (normalized) char else char.lowercaseChar()) - word[i]
                if (diff != 0) return diff
            }
            return 0
        }
    }

    private fun String.mayBeIdentifier(): Boolean =
        '/' in this || '.' in this || ':' in this || '%' in this || trimStart().startsWith("PMC", ignoreCase = true)

    private fun String.exactIdentifierKeys(): Set<String> = buildSet {
        IdentifierNormalizer.doiOrNull(this@exactIdentifierKeys)
            ?.let { add(IdentityResolver.exactKey(PaperIdentifier(IdentifierType.DOI, it))) }
        IdentifierNormalizer.arxivOrNull(this@exactIdentifierKeys)?.baseId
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
        if (all { it.code < asciiWord.size }) {
            return buildString(length) {
                var separator = false
                for (char in this@normalizedSearchText) {
                    if (asciiWord[char.code]) {
                        if (separator) append(' ')
                        append(char.lowercaseChar())
                        separator = false
                    } else {
                        separator = isNotEmpty()
                    }
                }
            }
        }
        val text = Normalizer.normalize(this, Normalizer.Form.NFKD).lowercase()
        return buildString(text.length) {
            var i = 0
            var separator = false
            while (i < text.length) {
                val cp = text.codePointAt(i)
                i += Character.charCount(cp)
                when (Character.getType(cp)) {
                    Character.SURROGATE.toInt() -> return text.replace(marks, "").replace(separators, " ").trim()
                    Character.NON_SPACING_MARK.toInt(), Character.COMBINING_SPACING_MARK.toInt(),
                    Character.ENCLOSING_MARK.toInt() -> continue
                    Character.UPPERCASE_LETTER.toInt(), Character.LOWERCASE_LETTER.toInt(), Character.TITLECASE_LETTER.toInt(),
                    Character.MODIFIER_LETTER.toInt(), Character.OTHER_LETTER.toInt(), Character.DECIMAL_DIGIT_NUMBER.toInt(),
                    Character.LETTER_NUMBER.toInt(), Character.OTHER_NUMBER.toInt() -> {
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
