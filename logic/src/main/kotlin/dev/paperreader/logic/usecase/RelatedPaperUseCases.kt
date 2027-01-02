package dev.paperreader.logic.usecase

import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.PaperIdentifier
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.domain.repository.LibraryRepository
import dev.paperreader.logic.provider.PaperProvider
import dev.paperreader.logic.provider.PaperRelation
import dev.paperreader.logic.provider.ProviderCapability
import dev.paperreader.logic.provider.ProviderException
import dev.paperreader.logic.provider.ProviderManager
import dev.paperreader.logic.provider.ProviderRole
import dev.paperreader.logic.provider.RelatedPapersQuery
import dev.paperreader.logic.provider.RemotePaper
import kotlinx.coroutines.CancellationException

data class RelatedPapersPageKey internal constructor(
    val providerId: String,
    val relation: PaperRelation,
    val paper: PaperIdentifier,
    val cursor: String,
    internal val seenCursors: Set<String> = setOf(cursor),
)

sealed interface RelatedPapersResult {
    data class Loaded(
        val providerId: String,
        val papers: List<RemotePaper>,
        val next: RelatedPapersPageKey?,
    ) : RelatedPapersResult

    data object PaperNotFound : RelatedPapersResult

    data object NoProvider : RelatedPapersResult

    data object NoIdentifier : RelatedPapersResult

    data class Failed(val providerId: String, val error: ProviderException) : RelatedPapersResult
}

class LoadRelatedPapers(
    private val repository: LibraryRepository,
    private val providerManager: ProviderManager,
) {
    suspend fun await(workId: WorkId, relation: PaperRelation): RelatedPapersResult {
        val work = repository.get(workId)?.work ?: return RelatedPapersResult.PaperNotFound
        val providers = citationProviders()
        if (providers.isEmpty()) return RelatedPapersResult.NoProvider
        for (provider in providers) {
            val paper = lookupIdentifier(provider, work.identifiers) ?: continue
            return load(provider, RelatedPapersQuery(relation, paper, PAGE_SIZE))
        }
        return RelatedPapersResult.NoIdentifier
    }

    suspend fun await(next: RelatedPapersPageKey): RelatedPapersResult {
        val provider = providerManager.getAll()
            .firstOrNull { it.descriptor.id == next.providerId }
            ?.takeIf { ProviderCapability.CITATION_GRAPH in it.descriptor.capabilities }
            ?: return RelatedPapersResult.NoProvider
        return load(provider, RelatedPapersQuery(next.relation, next.paper, PAGE_SIZE, next.cursor), next.seenCursors)
    }

    private suspend fun load(
        provider: PaperProvider,
        query: RelatedPapersQuery,
        seenCursors: Set<String> = emptySet(),
    ): RelatedPapersResult {
        val providerId = provider.descriptor.id
        return try {
            val page = provider.related(query)
            RelatedPapersResult.Loaded(
                providerId = providerId,
                papers = page.items,
                next = page.nextCursor
                    ?.takeIf { page.items.isNotEmpty() && it != query.cursor && it !in seenCursors }
                    ?.let { RelatedPapersPageKey(providerId, query.relation, query.paper, it, seenCursors + it) },
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: ProviderException) {
            RelatedPapersResult.Failed(providerId, error)
        } catch (error: Exception) {
            RelatedPapersResult.Failed(providerId, ProviderException.Unavailable(error))
        }
    }

    private fun citationProviders(): List<PaperProvider> = providerManager.getAll()
        .filter { ProviderCapability.CITATION_GRAPH in it.descriptor.capabilities }
        .sortedWith(
            compareBy<PaperProvider> { ProviderRole.SEARCH_ENGINE !in it.descriptor.roles }
                .thenBy { it.descriptor.id },
        )

    private fun lookupIdentifier(provider: PaperProvider, identifiers: Set<PaperIdentifier>): PaperIdentifier? =
        identifiers.firstOrNull {
            it.type == IdentifierType.PROVIDER && it.authority == provider.descriptor.id
        } ?: EXACT_ORDER.firstNotNullOfOrNull { type -> identifiers.firstOrNull { it.type == type } }

    private companion object {
        const val PAGE_SIZE = 20
        val EXACT_ORDER = listOf(IdentifierType.DOI, IdentifierType.ARXIV, IdentifierType.PMID, IdentifierType.PMCID)
    }
}
