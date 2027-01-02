package dev.paperreader.app.ui.model

import androidx.compose.runtime.Immutable
import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.LibraryPaper
import dev.paperreader.logic.domain.ManifestationType
import dev.paperreader.logic.domain.PaperCollection
import dev.paperreader.logic.domain.PaperIdentifier
import dev.paperreader.logic.domain.ReadingStatus
import dev.paperreader.logic.domain.TagSummary
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.domain.history.ReadingHistoryEntry
import dev.paperreader.logic.domain.identity.IdentityResolver
import dev.paperreader.logic.provider.RemotePaper
import dev.paperreader.logic.usecase.SearchResultCluster
import java.net.URI
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

@Immutable
data class ManifestationUi(
    val id: String,
    val type: ManifestationType,
    val source: String,
    val version: String?,
    val publishedDate: LocalDate?,
    val landingPageUrl: String?,
    val pdfUrl: String?,
    val license: String?,
    val localCopy: LocalCopyUi?,
)

@Immutable
data class LocalCopyUi(
    val sha256: String,
    val byteLength: Long,
    val updatedAt: Instant,
)

sealed interface PaperTitleUi {
    val id: String
    val title: String
}

internal data class TaskPaperTitleUi(
    override val id: String,
    override val title: String,
) : PaperTitleUi

@Immutable
data class PaperUi(
    override val id: String,
    override val title: String,
    val authors: List<String>,
    val savedAt: Instant,
    val updatedAt: Instant,
    val publishedDate: LocalDate?,
    val sources: List<String>,
    val primaryIdentifier: PaperIdentifier?,
    val identifiers: List<PaperIdentifier>,
    val abstractText: String?,
    val progress: Float,
    val status: ReadingStatus,
    val subjects: List<String>,
    val manifestations: List<ManifestationUi>,
    val collectionIds: Set<Long> = emptySet(),
    val tags: List<PaperTagUi> = emptyList(),
    val annotationCount: Int = 0,
    val highlightTexts: List<String> = emptyList(),
    val publicationYear: Int? = null,
    val lastReadAt: Instant? = null,
    val lastReadManifestationId: String? = null,
    val lastReadInPdf: Boolean = false,
    val paperNote: String? = null,
    val readLaterPosition: Int? = null,
) : PaperTitleUi

@Immutable
data class PaperCollectionUi(
    val id: Long,
    val name: String,
    val paperCount: Int = 0,
)

@Immutable
data class PaperTagUi(
    val id: Long,
    val name: String,
)

@Immutable
data class TagSummaryUi(
    val id: Long,
    val name: String,
    val paperCount: Int,
)

@Immutable
data class SearchPaperUi(
    val key: String,
    val title: String,
    val authors: List<String>,
    val publishedDate: LocalDate?,
    val sources: List<String>,
    val sourceDisplayNames: List<String> = sources.map(String::displayProviderName),
    val primaryIdentifier: PaperIdentifier?,
    val identifiers: List<PaperIdentifier>,
    val abstractText: String?,
    val subjects: List<String>,
    val manifestations: List<SearchManifestationUi>,
    val citationMetrics: SearchCitationMetricsUi?,
    val records: List<RemotePaper>,
    val publicationYear: Int? = null,
)

@Immutable
data class SearchManifestationUi(
    val source: String,
    val sourceDisplayName: String,
    val type: ManifestationType,
    val version: String?,
    val publishedDate: LocalDate?,
    val landingPageUrl: String?,
    val pdfUrl: String?,
    val license: String?,
)

@Immutable
data class SearchCitationMetricsUi(
    val count: Int,
    val sourceDisplayName: String,
    val observedAt: Instant,
)

@Immutable
data class ReadingHistoryUi(
    val workId: String,
    val title: String,
    val lastReadAt: Instant,
    val totalReadDuration: Duration,
    val sessionCount: Int,
    val progression: Float,
)

fun LibraryPaper.toPaperUi(highlightTexts: List<String> = emptyList()): PaperUi {
    val orderedIdentifiers = work.identifiers.sortedWith(identifierComparator)
    val orderedManifestations = manifestations
        .sortedWith(
            compareBy<dev.paperreader.logic.domain.PaperManifestation>(
                { manifestationPriority.getValue(it.type) },
                { it.publishedDate },
                { it.sourceProvider.lowercase() },
                { it.id.value },
            ),
        )
        .map { manifestation ->
            ManifestationUi(
                id = manifestation.id.value,
                type = manifestation.type,
                source = manifestation.sourceProvider,
                version = manifestation.version,
                publishedDate = manifestation.publishedDate,
                landingPageUrl = manifestation.landingPageUrl,
                pdfUrl = manifestation.pdfUrl,
                license = manifestation.license,
                localCopy = localArtifacts[manifestation.id]?.let { artifact ->
                    LocalCopyUi(
                        sha256 = artifact.sha256,
                        byteLength = artifact.byteLength,
                        updatedAt = artifact.updatedAt,
                    )
                },
            )
        }
    return PaperUi(
        id = work.id.value,
        title = work.title,
        authors = work.authors.map { it.displayName },
        savedAt = work.createdAt,
        updatedAt = work.updatedAt,
        publishedDate = work.publishedDate,
        publicationYear = work.publicationYear,
        sources = orderedManifestations.map(ManifestationUi::source).distinct(),
        primaryIdentifier = orderedIdentifiers.firstOrNull(),
        identifiers = orderedIdentifiers,
        abstractText = work.abstractText?.takeIf(String::isNotBlank),
        progress = readingState?.locator?.progression?.toFloat()?.coerceIn(0f, 1f) ?: 0f,
        status = readingState?.status ?: ReadingStatus.UNREAD,
        subjects = work.subjects.sorted(),
        manifestations = orderedManifestations,
        collectionIds = collectionIds.map { it.value }.toSet(),
        tags = tags.map { PaperTagUi(it.id.value, it.name) },
        annotationCount = annotationCount,
        highlightTexts = highlightTexts,
        lastReadAt = readingState
            ?.takeIf { it.status != ReadingStatus.UNREAD || (it.locator?.progression ?: 0.0) > 0.0 }
            ?.updatedAt,
        lastReadManifestationId = readingState?.manifestationId?.value,
        lastReadInPdf = readingState?.locator?.pageIndex != null,
        paperNote = paperNote,
        readLaterPosition = readLaterPosition,
    )
}

fun PaperCollection.toPaperCollectionUi() = PaperCollectionUi(id.value, name)

fun TagSummary.toTagSummaryUi() = TagSummaryUi(tag.id.value, tag.name, paperCount)

fun SearchResultCluster.toSearchPaperUi(providerNames: Map<String, String> = emptyMap()): SearchPaperUi {
    val orderedRecords = records.sortedWith(
        compareByDescending<RemotePaper> { !it.abstractText.isNullOrBlank() }
            .thenByDescending { it.identifiers.size }
            .thenByDescending { it.manifestations.size }
            .thenBy { it.providerId.lowercase() }
            .thenBy { it.providerRecordId },
    )
    val primary = orderedRecords.first()
    val identifiers = orderedRecords.flatMap { it.identifiers }
        .filterNot { it.type == IdentifierType.PROVIDER }
        .distinct()
        .sortedWith(identifierComparator)
    val citationMetrics = orderedRecords.mapNotNull(RemotePaper::citationMetrics)
        .sortedWith(
            compareBy<dev.paperreader.logic.provider.CitationMetrics> {
                if (it.sourceId == "semanticscholar") 0 else 1
            }
                .thenByDescending { it.observedAt }
                .thenBy { it.sourceId },
        )
        .firstOrNull()
    return SearchPaperUi(
        key = records.first().let { "${it.providerId}:${it.providerRecordId}" },
        title = primary.title,
        authors = primary.authors.map { it.displayName },
        publishedDate = primary.publishedDate,
        publicationYear = primary.publicationYear,
        sources = orderedRecords.map { it.providerId }.distinct().sorted(),
        sourceDisplayNames = orderedRecords.map { record ->
            providerNames[record.providerId] ?: record.providerId.displayProviderName()
        }.distinct().sorted(),
        primaryIdentifier = identifiers.firstOrNull(),
        identifiers = identifiers,
        abstractText = orderedRecords.firstNotNullOfOrNull { it.abstractText?.takeIf(String::isNotBlank) },
        subjects = orderedRecords.flatMap { it.subjects }.distinct().sorted(),
        manifestations = orderedRecords.flatMap { record ->
            record.manifestations.map { manifestation ->
                SearchManifestationUi(
                    source = record.providerId,
                    sourceDisplayName = providerNames[record.providerId] ?: record.providerId.displayProviderName(),
                    type = manifestation.type,
                    version = manifestation.version,
                    publishedDate = manifestation.publishedDate,
                    landingPageUrl = manifestation.landingPageUrl,
                    pdfUrl = manifestation.pdfUrl,
                    license = manifestation.license,
                )
            }
        }.distinct().sortedWith(
            compareBy<SearchManifestationUi>(
                { manifestationPriority.getValue(it.type) },
                { it.source.lowercase() },
                { it.version.orEmpty() },
                { it.landingPageUrl.orEmpty() },
            ),
        ),
        citationMetrics = citationMetrics?.let { metrics ->
            SearchCitationMetricsUi(
                count = metrics.count,
                sourceDisplayName = providerNames[metrics.sourceId] ?: metrics.sourceId.displayProviderName(),
                observedAt = metrics.observedAt,
            )
        },
        records = orderedRecords,
    )
}

internal class SavedPaperIndex(library: Map<WorkId, Set<PaperIdentifier>>) {
    val workIds = library.keys.mapTo(hashSetOf()) { it.value }

    private val uniqueOwners = buildMap<String, String?> {
        for ((workId, identifiers) in library) {
            for (key in IdentityResolver.exactKeys(identifiers)) {
                put(key, if (containsKey(key)) null else workId.value)
            }
        }
    }

    fun savedWorkIdsFor(
        results: List<SearchPaperUi>,
        newlySaved: Map<String, String> = emptyMap(),
    ): Map<String, String> = buildMap {
        for (result in results) {
            val owner = uniqueOwner(result, newlySaved[result.key])
            if (owner != null) put(result.key, owner)
        }
    }

    private fun uniqueOwner(result: SearchPaperUi, newlySaved: String?): String? {
        var owner = newlySaved
        for (record in result.records) {
            val providerId = PaperIdentifier(IdentifierType.PROVIDER, record.providerRecordId, record.providerId)
            for (key in IdentityResolver.exactKeys(record.identifiers + providerId)) {
                if (key !in uniqueOwners) continue
                val match = uniqueOwners[key] ?: return null
                if (owner != null && owner != match) return null
                owner = match
            }
        }
        return owner
    }
}

fun ReadingHistoryEntry.toReadingHistoryUi() = ReadingHistoryUi(
    workId = workId.value,
    title = title,
    lastReadAt = lastReadAt,
    totalReadDuration = totalReadDuration,
    sessionCount = sessionCount,
    progression = progression.toFloat().coerceIn(0f, 1f),
)

internal fun PaperUi.citationText(): String = buildString {
    val names = authors.filter { it.isNotBlank() }.joinToString(", ") { it.trim() }
    if (names.isNotEmpty()) append(names).append(' ')
    (publishedDate?.year ?: publicationYear)?.let { append("($it). ") }
    append(title.trim())
    primaryIdentifier?.takeUnless { it.type == IdentifierType.PROVIDER }?.let { append(' ').append(it.displayValue()) }
}

fun PaperIdentifier.displayValue(): String = when (type) {
    IdentifierType.DOI -> "doi:$value"
    IdentifierType.ARXIV -> "arXiv:$value"
    IdentifierType.PMID -> "PMID:$value"
    IdentifierType.PMCID -> "PMCID:$value"
    IdentifierType.PROVIDER -> "${authority.orEmpty()}:$value"
}

fun String.displayProviderName(): String = when (lowercase()) {
    "arxiv" -> "arXiv"
    "semanticscholar" -> "Semantic Scholar"
    "crossref" -> "Crossref"
    "europepmc" -> "Europe PMC"
    "local-pdf" -> "Local PDF"
    else -> this
}

fun String.safeWebUrlOrNull(): String? = takeIf {
    runCatching {
        val uri = URI(it)
        uri.scheme?.lowercase() in setOf("http", "https") && !uri.host.isNullOrBlank()
    }.getOrDefault(false)
}

private val identifierPriority = mapOf(
    IdentifierType.DOI to 0,
    IdentifierType.ARXIV to 1,
    IdentifierType.PMID to 2,
    IdentifierType.PMCID to 3,
    IdentifierType.PROVIDER to 4,
)

private val identifierComparator = compareBy<PaperIdentifier>(
    { identifierPriority.getValue(it.type) },
    { it.authority.orEmpty().lowercase() },
    { it.value.lowercase() },
)

private val manifestationPriority = mapOf(
    ManifestationType.VERSION_OF_RECORD to 0,
    ManifestationType.ACCEPTED_MANUSCRIPT to 1,
    ManifestationType.PREPRINT to 2,
    ManifestationType.OTHER to 3,
)
