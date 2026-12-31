package dev.paperreader.app.ui.model

import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.state.asLoadState
import dev.paperreader.logic.domain.LibraryHighlightText
import dev.paperreader.logic.domain.LibraryPaper
import dev.paperreader.logic.domain.ReadingStatus
import dev.paperreader.logic.domain.WorkId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.text.Normalizer
import java.time.Instant
import java.util.Locale
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

internal fun Flow<Map<WorkId, String>>.asTaskTitlesState(scope: CoroutineScope): StateFlow<LoadState<List<PaperTitleUi>>> =
    map { titles -> titles.map { (id, title) -> TaskPaperTitleUi(id.value, title) } }
        .flowOn(Dispatchers.Default)
        .asLoadState(scope) { it }

internal fun Flow<List<LibraryPaper>>.asLibraryState(
    highlights: Flow<List<LibraryHighlightText>>,
    scope: CoroutineScope,
): StateFlow<LoadState<List<PaperUi>>> =
    combine(this, highlights) { papers, annotations -> papers.toPaperUis(annotations) }
        .flowOn(Dispatchers.Default)
        .asLoadState(scope) { it }

internal fun List<LibraryPaper>.toPaperUis(highlights: List<LibraryHighlightText>): List<PaperUi> {
    val highlightTextsByWork = highlights.groupBy({ it.workId.value }) { row ->
        listOfNotNull(row.quote, row.note)
    }
    return map { paper -> paper.toPaperUi(highlightTextsByWork[paper.work.id.value].orEmpty().flatten()) }
}

enum class LibraryLayout(
    val storageKey: String,
) {
    LIST("list"),
    GRID("grid"),
    ;

    companion object {
        fun fromStorageKey(value: String?): LibraryLayout =
            entries.firstOrNull { it.storageKey == value } ?: LIST
    }
}

enum class LibraryStatusFilter {
    ALL,
    UNREAD,
    READING,
    FINISHED,
    ANNOTATED,
    DOWNLOADED,
}

enum class LibrarySortOrder {
    RECENTLY_SAVED,
    RECENTLY_READ,
    TITLE,
    NEWEST_PUBLICATION,
}

internal fun List<PaperUi>.sortedLibrary(sortOrder: LibrarySortOrder): List<PaperUi> {
    return when (sortOrder) {
        LibrarySortOrder.RECENTLY_SAVED -> sortedWith(
            compareByDescending<PaperUi> { it.savedAt }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
        )

        LibrarySortOrder.RECENTLY_READ -> sortedWith(
            compareByDescending<PaperUi, Instant?>(nullsFirst()) { it.lastReadAt }
                .thenByDescending { it.savedAt }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
        )

        LibrarySortOrder.TITLE -> sortedWith(
            compareBy<PaperUi, String>(String.CASE_INSENSITIVE_ORDER) { it.title }
                .thenByDescending { it.savedAt },
        )

        LibrarySortOrder.NEWEST_PUBLICATION -> sortedWith(
            compareByDescending<PaperUi> { it.publishedDate?.year ?: it.publicationYear }
                .thenByDescending { it.publishedDate }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
        )
    }
}

internal fun List<PaperUi>.tagIds(): Set<Long> = asSequence().flatMap { it.tags.asSequence() }.mapTo(hashSetOf()) { it.id }

internal fun List<PaperUi>.tagChoices(): List<PaperTagUi> = asSequence()
    .flatMap { it.tags.asSequence() }
    .distinctBy { it.id }
    .sortedBy { it.name.lowercase(Locale.ROOT) }
    .toList()

internal fun List<PaperUi>.filterLibrary(
    query: String,
    statusFilter: LibraryStatusFilter,
    collectionId: Long? = null,
    tagIds: Set<Long> = emptySet(),
    context: CoroutineContext = EmptyCoroutineContext,
): List<PaperUi> {
    val needle = query.trim()
    if (needle.isEmpty() && statusFilter == LibraryStatusFilter.ALL && collectionId == null && tagIds.isEmpty()) {
        return this
    }

    return map(::LibrarySearchEntry)
        .filterEntries(needle, statusFilter, collectionId, tagIds, context)
        .map { it.paper }
}

private class LibrarySearchEntry(val paper: PaperUi) {
    private val title = paper.title.foldCase()
    private val tagNames = paper.tags.map { it.name.foldCase() }
    private val authors = paper.authors.map { it.foldCase() }
    private val subjects = paper.subjects.map { it.foldCase() }
    private val identifiers = paper.identifiers.map { it.displayValue().foldCase() }
    private val abstractText = paper.abstractText?.foldCase()
    private val highlightTexts = paper.highlightTexts.map { it.foldCase() }
    private val paperNote = paper.paperNote?.foldCase()
    private val year = paper.publishedDate?.year ?: paper.publicationYear
    private val joinedAuthors by lazy { authors.joinToString(" ") }
    private val joinedSubjects by lazy { subjects.joinToString(" ") }
    private val joinedIdentifiers by lazy { identifiers.joinToString(" ") }
    private val joinedHighlightTexts by lazy { highlightTexts.joinToString(" ") }

    fun matches(query: String, foldedQuery: String, terms: List<String>): Boolean {
        if (matchesTerm(query, foldedQuery)) return true
        if (query.none(Char::isWhitespace)) return false
        if (joinedAuthors.contains(foldedQuery) ||
            joinedSubjects.contains(foldedQuery) ||
            joinedIdentifiers.contains(foldedQuery) ||
            joinedHighlightTexts.contains(foldedQuery) ||
            paperNote?.contains(foldedQuery) == true
        ) {
            return true
        }
        return terms.size > 1 && terms.all { term -> matchesTerm(term, term) }
    }

    private fun matchesTerm(term: String, foldedTerm: String): Boolean =
        title.contains(foldedTerm) ||
            tagNames.any { it.contains(foldedTerm) } ||
            authors.any { it.contains(foldedTerm) } ||
            subjects.any { it.contains(foldedTerm) } ||
            identifiers.any { it.contains(foldedTerm) } ||
            (year != null && year.toString().contains(term)) ||
            abstractText?.contains(foldedTerm) == true ||
            highlightTexts.any { it.contains(foldedTerm) } ||
            paperNote?.contains(foldedTerm) == true
}

private val WHITESPACE = Regex("\\s+")

private fun List<LibrarySearchEntry>.filterEntries(
    needle: String,
    statusFilter: LibraryStatusFilter,
    collectionId: Long?,
    tagIds: Set<Long>,
    context: CoroutineContext,
): List<LibrarySearchEntry> {
    val status = statusFilter.toReadingStatus()
    val foldedNeedle = needle.foldCase()
    val terms = foldedNeedle.split(WHITESPACE).filter(String::isNotEmpty)
    return filterIndexed { index, entry ->
        if (index % 64 == 0) context.ensureActive()
        val paper = entry.paper
        (status == null || paper.status == status) &&
            (statusFilter != LibraryStatusFilter.ANNOTATED || paper.annotationCount > 0) &&
            (statusFilter != LibraryStatusFilter.DOWNLOADED || paper.isDownloaded()) &&
            (collectionId == null || collectionId in paper.collectionIds) &&
            (tagIds.isEmpty() || paper.tags.any { it.id in tagIds }) &&
            (needle.isEmpty() || entry.matches(needle, foldedNeedle, terms))
    }
}

private fun String.foldCase(): String {
    val normalized = Normalizer.normalize(this, Normalizer.Form.NFC)
    val folded = StringBuilder(normalized.length)
    var index = 0
    while (index < normalized.length) {
        val codePoint = normalized.codePointAt(index)
        folded.appendCodePoint(Character.toLowerCase(Character.toUpperCase(codePoint)))
        index += Character.charCount(codePoint)
    }
    return folded.toString()
}

private fun LibraryStatusFilter.toReadingStatus(): ReadingStatus? = when (this) {
    LibraryStatusFilter.ALL -> null
    LibraryStatusFilter.UNREAD -> ReadingStatus.UNREAD
    LibraryStatusFilter.READING -> ReadingStatus.READING
    LibraryStatusFilter.FINISHED -> ReadingStatus.FINISHED
    LibraryStatusFilter.ANNOTATED -> null
    LibraryStatusFilter.DOWNLOADED -> null
}

private fun PaperUi.isDownloaded(): Boolean = manifestations.any { it.localCopy != null }

internal fun List<PaperUi>.continueReadingCandidate(): PaperUi? = asSequence()
    .filter { it.status == ReadingStatus.READING && it.progress in 0.01f..0.99f }
    .mapNotNull { paper -> paper.lastReadAt?.let { paper to it } }
    .maxByOrNull { it.second }
    ?.first

internal data class PaperReadingTarget(val manifestationId: String, val pdf: Boolean)

internal fun PaperUi.readingTarget(resume: Boolean): PaperReadingTarget? {
    val lastRead = manifestations.firstOrNull { resume && it.id == lastReadManifestationId }
    if (lastRead != null) {
        if (lastReadInPdf && lastRead.localCopy != null) return PaperReadingTarget(lastRead.id, pdf = true)
        if (!lastReadInPdf && lastRead.isMobileReadable()) return PaperReadingTarget(lastRead.id, pdf = false)
    }
    return manifestations.firstOrNull { it.isMobileReadable() }?.let { PaperReadingTarget(it.id, pdf = false) }
        ?: manifestations.firstOrNull { it.localCopy != null }?.let { PaperReadingTarget(it.id, pdf = true) }
}

private fun ManifestationUi.isMobileReadable(): Boolean = source.equals("arxiv", ignoreCase = true)

internal fun List<PaperUi>.statusCounts(): Map<LibraryStatusFilter, Int> {
    var unread = 0
    var reading = 0
    var finished = 0
    var annotated = 0
    var downloaded = 0
    for (paper in this) {
        when (paper.status) {
            ReadingStatus.UNREAD -> unread++
            ReadingStatus.READING -> reading++
            ReadingStatus.FINISHED -> finished++
        }
        if (paper.annotationCount > 0) annotated++
        if (paper.isDownloaded()) downloaded++
    }
    return mapOf(
        LibraryStatusFilter.ALL to size,
        LibraryStatusFilter.UNREAD to unread,
        LibraryStatusFilter.READING to reading,
        LibraryStatusFilter.FINISHED to finished,
        LibraryStatusFilter.ANNOTATED to annotated,
        LibraryStatusFilter.DOWNLOADED to downloaded,
    )
}

internal class LibraryResults private constructor(
    private val sorted: List<LibrarySearchEntry>,
    private val query: String,
    private val status: LibraryStatusFilter,
    private val collectionId: Long?,
    private val tagIds: Set<Long>,
    private val visibleEntries: List<LibrarySearchEntry> = sorted,
) {
    constructor(sorted: List<PaperUi>) : this(sorted.map(::LibrarySearchEntry), "", LibraryStatusFilter.ALL, null, emptySet())

    val visible: List<PaperUi> = visibleEntries.map { it.paper }

    fun matches(text: String, filter: LibraryStatusFilter, collection: Long?, tags: Set<Long> = emptySet()): Boolean =
        query == text.trim() && status == filter && collectionId == collection && tagIds == tags

    fun filter(
        text: String,
        filter: LibraryStatusFilter,
        collection: Long?,
        tags: Set<Long> = emptySet(),
        context: CoroutineContext = EmptyCoroutineContext,
    ): LibraryResults {
        val needle = text.trim()
        // A combining mark can change the last character of the previous prefix.
        val candidates = if (filter == status && collection == collectionId && tags == tagIds &&
            needle.foldCase().startsWith(query.foldCase())
        ) {
            visibleEntries
        } else {
            sorted
        }
        val matches = candidates.filterEntries(needle, filter, collection, tags, context)
        return LibraryResults(sorted, needle, filter, collection, tags, matches)
    }
}
