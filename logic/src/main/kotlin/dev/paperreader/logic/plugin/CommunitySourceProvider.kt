package dev.paperreader.logic.plugin

import dev.paperreader.extensions.api.ExtensionFailure
import dev.paperreader.extensions.api.ExtensionFailureCode
import dev.paperreader.extensions.api.SourceExtensionDescriptor
import dev.paperreader.extensions.api.SourceGetPaperRequest
import dev.paperreader.extensions.api.SourcePaperRecord
import dev.paperreader.extensions.api.SourceSearchPage
import dev.paperreader.extensions.api.SourceSearchRequest
import dev.paperreader.extensions.api.SourceSearchSort
import dev.paperreader.extensions.api.SourceIdentifierType
import dev.paperreader.extensions.api.SourceRole
import dev.paperreader.extensions.api.SourcePaperRelation
import dev.paperreader.extensions.api.SourceRelatedPapersRequest
import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.ManifestationType
import dev.paperreader.logic.domain.PaperAuthor
import dev.paperreader.logic.domain.PaperIdentifier
import dev.paperreader.logic.provider.PaperProvider
import dev.paperreader.logic.provider.CitationMetrics
import dev.paperreader.logic.provider.PaperSearchQuery
import dev.paperreader.logic.provider.PaperRelation
import dev.paperreader.logic.provider.RelatedPapersQuery
import dev.paperreader.logic.provider.ProviderDescriptor
import dev.paperreader.logic.provider.ProviderCapability
import dev.paperreader.logic.provider.ProviderRole
import dev.paperreader.logic.provider.ProviderException
import dev.paperreader.logic.provider.ProviderPage
import dev.paperreader.logic.provider.RemoteManifestation
import dev.paperreader.logic.provider.RemotePaper
import dev.paperreader.logic.provider.SearchSort
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeParseException
import java.util.UUID
import kotlinx.coroutines.CancellationException

internal interface SourceExtensionTransport {
    val descriptor: SourceExtensionDescriptor

    suspend fun search(request: SourceSearchRequest): SourceSearchPage

    suspend fun getPaper(request: SourceGetPaperRequest): SourcePaperRecord?

    suspend fun getReadableDocument(request: dev.paperreader.extensions.api.SourceGetReadableDocumentRequest): RemoteReadableDocument

    suspend fun getRelatedPapers(request: SourceRelatedPapersRequest): SourceSearchPage
}

internal data class RemoteReadableDocument(
    val metadata: dev.paperreader.extensions.api.SourceReadableDocumentMetadata,
    val body: ByteArray,
)

internal class CommunitySourceProvider(
    private val transport: SourceExtensionTransport,
) : PaperProvider {
    override val descriptor = ProviderDescriptor(
        id = transport.descriptor.providerId,
        displayName = transport.descriptor.displayName,
        minimumRequestIntervalMillis = transport.descriptor.minimumRequestIntervalMillis,
        roles = transport.descriptor.roles.mapTo(linkedSetOf()) { it.toProviderRole() },
        capabilities = buildSet {
            if (dev.paperreader.extensions.api.SourceCapability.SEARCH in transport.descriptor.capabilities) {
                add(ProviderCapability.DISCOVERY)
            }
            if (dev.paperreader.extensions.api.SourceCapability.DETAILS in transport.descriptor.capabilities) {
                add(ProviderCapability.METADATA_RESOLUTION)
            }
            if (dev.paperreader.extensions.api.SourceCapability.READABLE_DOCUMENT in transport.descriptor.capabilities) {
                add(ProviderCapability.READABLE_DOCUMENT)
            }
            if (dev.paperreader.extensions.api.SourceCapability.CITATION_GRAPH in transport.descriptor.capabilities) {
                add(ProviderCapability.CITATION_GRAPH)
            }
        },
        identifierLookupTypes = transport.descriptor.identifierLookupTypes.mapTo(linkedSetOf()) {
            it.toIdentifierType()
        },
        supportedSorts = transport.descriptor.supportedSorts.mapTo(linkedSetOf()) { it.toSearchSort() },
    )

    override suspend fun search(query: PaperSearchQuery): ProviderPage = translateFailures {
        val response = transport.search(
            SourceSearchRequest(
                requestId = newRequestId(),
                query = query.text,
                limit = query.limit.coerceAtMost(dev.paperreader.extensions.api.PaperExtensionContract.MAX_RESULTS_PER_PAGE),
                cursor = query.cursor,
                sort = query.sort.toExtensionSort(),
            ),
        )
        ProviderPage(
            items = response.records.map(::toRemotePaper),
            nextCursor = response.nextCursor,
        )
    }

    override suspend fun get(recordId: String): RemotePaper? = translateFailures {
        transport.getPaper(
            SourceGetPaperRequest(
                requestId = newRequestId(),
                providerRecordId = recordId,
            ),
        )?.let(::toRemotePaper)
    }

    override suspend fun related(query: RelatedPapersQuery): ProviderPage {
        if (ProviderCapability.CITATION_GRAPH !in descriptor.capabilities) {
            throw UnsupportedOperationException("${descriptor.id} has no citation graph")
        }
        val paper = query.paper
        val byRecord = paper.type == IdentifierType.PROVIDER
        require(!byRecord || paper.authority == descriptor.id) { "Record belongs to another provider" }
        val request = SourceRelatedPapersRequest(
            requestId = newRequestId(),
            relation = when (query.relation) {
                PaperRelation.REFERENCES -> SourcePaperRelation.REFERENCES
                PaperRelation.CITATIONS -> SourcePaperRelation.CITATIONS
            },
            limit = query.limit,
            providerRecordId = paper.value.takeIf { byRecord },
            identifierType = if (byRecord) null else paper.type.toSourceIdentifierType(),
            identifier = paper.value.takeUnless { byRecord },
            cursor = query.cursor,
        )
        return translateFailures {
            val response = transport.getRelatedPapers(request)
            ProviderPage(
                items = response.records.map(::toRemotePaper),
                nextCursor = response.nextCursor,
            )
        }
    }

    private fun toRemotePaper(record: SourcePaperRecord): RemotePaper {
        return try {
            val identifiers = buildSet {
                add(PaperIdentifier(IdentifierType.PROVIDER, record.providerRecordId, descriptor.id))
                record.doi?.takeIf(String::isNotBlank)?.let { add(PaperIdentifier(IdentifierType.DOI, it)) }
                record.arxivId?.takeIf(String::isNotBlank)?.let { add(PaperIdentifier(IdentifierType.ARXIV, it)) }
                record.pmid?.takeIf(String::isNotBlank)?.let { add(PaperIdentifier(IdentifierType.PMID, it)) }
                record.pmcid?.takeIf(String::isNotBlank)?.let { add(PaperIdentifier(IdentifierType.PMCID, it)) }
            }
            identifiers.forEach { identifier ->
                dev.paperreader.logic.domain.identity.IdentifierNormalizer.canonical(identifier)
            }
            val publishedDate = record.publishedDate?.let(LocalDate::parse)
            fun parseDate(raw: String): LocalDate =
                if (publishedDate != null && raw == record.publishedDate) publishedDate else LocalDate.parse(raw)

            RemotePaper(
                providerId = descriptor.id,
                providerRecordId = record.providerRecordId,
                title = record.title,
                abstractText = record.abstractText,
                authors = record.authors.map(::PaperAuthor),
                identifiers = identifiers,
                subjects = record.subjects,
                publishedDate = publishedDate,
                publicationYear = record.publicationYear,
                updatedAt = record.updatedAt?.let { raw ->
                    parseInstantOrNull(raw) ?: parseDate(raw).atStartOfDay(ZoneOffset.UTC).toInstant()
                },
                manifestations = record.manifestations.map { manifestation ->
                    RemoteManifestation(
                        type = when (manifestation.type) {
                            "preprint" -> ManifestationType.PREPRINT
                            "accepted_manuscript" -> ManifestationType.ACCEPTED_MANUSCRIPT
                            "version_of_record" -> ManifestationType.VERSION_OF_RECORD
                            else -> ManifestationType.OTHER
                        },
                        version = manifestation.version,
                        landingPageUrl = manifestation.landingPageUrl,
                        pdfUrl = manifestation.pdfUrl,
                        license = manifestation.license,
                        publishedDate = manifestation.publishedDate?.let(::parseDate),
                    )
                },
                citationMetrics = record.citationCount?.let { count ->
                    CitationMetrics(count = count, sourceId = descriptor.id, observedAt = Instant.now())
                },
            )
        } catch (error: IllegalArgumentException) {
            throw ProviderException.InvalidResponse(error)
        } catch (error: DateTimeParseException) {
            throw ProviderException.InvalidResponse(error)
        }
    }

    private fun parseInstantOrNull(raw: String): Instant? = try {
        if (raw.length == ISO_DATE_LENGTH) null else Instant.parse(raw)
    } catch (_: DateTimeParseException) {
        null
    }

    private suspend fun <T> translateFailures(block: suspend () -> T): T = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: SourceExtensionRequestException) {
        throw when (failure.failure.code) {
            ExtensionFailureCode.RATE_LIMITED -> ProviderException.RateLimited(
                failure.failure.retryAfterMillis ?: DEFAULT_RATE_LIMIT_BACKOFF_MILLIS,
            )
            ExtensionFailureCode.CANCELLED -> CancellationException(failure.failure.message)
            ExtensionFailureCode.UNAVAILABLE,
            ExtensionFailureCode.INTERNAL_ERROR,
            -> ProviderException.Unavailable(failure)
            ExtensionFailureCode.INVALID_REQUEST,
            ExtensionFailureCode.INVALID_RESPONSE,
            -> ProviderException.InvalidResponse(failure)
        }
    } catch (provider: ProviderException) {
        throw provider
    } catch (error: Exception) {
        throw ProviderException.Unavailable(error)
    }

    private fun newRequestId(): String = UUID.randomUUID().toString()
}

private const val ISO_DATE_LENGTH = 10
private const val DEFAULT_RATE_LIMIT_BACKOFF_MILLIS = 60_000L

internal class SourceExtensionRequestException(
    val failure: ExtensionFailure,
) : Exception(failure.message)

private fun SearchSort.toExtensionSort(): SourceSearchSort = when (this) {
    SearchSort.RELEVANCE -> SourceSearchSort.RELEVANCE
    SearchSort.NEWEST -> SourceSearchSort.NEWEST
    SearchSort.OLDEST -> SourceSearchSort.OLDEST
}

private fun SourceSearchSort.toSearchSort(): SearchSort = when (this) {
    SourceSearchSort.RELEVANCE -> SearchSort.RELEVANCE
    SourceSearchSort.NEWEST -> SearchSort.NEWEST
    SourceSearchSort.OLDEST -> SearchSort.OLDEST
}

private fun SourceRole.toProviderRole(): ProviderRole = when (this) {
    SourceRole.SEARCH_ENGINE -> ProviderRole.SEARCH_ENGINE
    SourceRole.CONTENT_SOURCE -> ProviderRole.CONTENT_SOURCE
    SourceRole.METADATA_ENGINE -> ProviderRole.METADATA_ENGINE
}

private fun IdentifierType.toSourceIdentifierType(): SourceIdentifierType = when (this) {
    IdentifierType.DOI -> SourceIdentifierType.DOI
    IdentifierType.ARXIV -> SourceIdentifierType.ARXIV
    IdentifierType.PMID -> SourceIdentifierType.PMID
    IdentifierType.PMCID -> SourceIdentifierType.PMCID
    IdentifierType.PROVIDER -> throw IllegalArgumentException("Provider records are not exact identifiers")
}

private fun SourceIdentifierType.toIdentifierType(): IdentifierType = when (this) {
    SourceIdentifierType.DOI -> IdentifierType.DOI
    SourceIdentifierType.ARXIV -> IdentifierType.ARXIV
    SourceIdentifierType.PMID -> IdentifierType.PMID
    SourceIdentifierType.PMCID -> IdentifierType.PMCID
}
