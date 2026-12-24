package dev.paperreader.logic.usecase

import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.PaperIdentifier
import dev.paperreader.logic.domain.identity.IdentityResolver
import dev.paperreader.logic.domain.isSafeHttpsPdfUrl
import dev.paperreader.logic.provider.PaperProvider
import dev.paperreader.logic.provider.PaperSearchQuery
import dev.paperreader.logic.provider.ProviderCapability
import dev.paperreader.logic.provider.ProviderException
import dev.paperreader.logic.provider.ProviderManager
import dev.paperreader.logic.provider.ProviderRole
import dev.paperreader.logic.provider.RemotePaper
import dev.paperreader.logic.provider.SearchSort
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.CancellationException

fun interface SavedPaperEnricher {
    suspend fun enrich(paper: RemotePaper): List<RemotePaper>
}

internal class ReadableManifestationResolver(
    private val providers: ProviderManager,
) : SavedPaperEnricher, OpenAccessPdfSource {
    override suspend fun enrich(paper: RemotePaper): List<RemotePaper> {
        if (paper.manifestations.any { it.pdfUrl.isSafeHttpsPdfUrl() }) return listOf(paper)
        return when (val lookup = find(paper)) {
            is OpenAccessPdfLookup.Found -> listOf(paper, lookup.match)
            else -> listOf(paper)
        }
    }

    override suspend fun find(paper: RemotePaper): OpenAccessPdfLookup {
        val identifiers = paper.identifiers
            .asSequence()
            .filter { it.type != IdentifierType.PROVIDER }
            .distinctBy { IdentityResolver.exactKeys(listOf(it)).single() }
            .toList()
        if (identifiers.isEmpty()) return OpenAccessPdfLookup.NoSource

        val contentProviders = providers.getAll()
            .filter { ProviderRole.CONTENT_SOURCE in it.descriptor.roles }
            .sortedWith(
                compareBy<PaperProvider> { if (it.descriptor.id.equals(paper.providerId, ignoreCase = true)) 0 else 1 }
                    .thenBy { it.descriptor.id },
            )
        var attempts = 0
        var failure: OpenAccessPdfFailure? = null
        var queried = false

        fun outcome(): OpenAccessPdfLookup = failure?.let(OpenAccessPdfLookup::Failed)
            ?: if (queried) OpenAccessPdfLookup.NotFound else OpenAccessPdfLookup.NoSource

        suspend fun <T> call(block: suspend () -> T): T? = try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            failure = failure ?: error.toLookupFailure()
            null
        }

        for (provider in contentProviders) {
            val supported = identifiers.filter { identifier ->
                identifier.type in provider.descriptor.identifierLookupTypes
            }
            if (supported.isEmpty()) continue
            queried = true

            if (provider.descriptor.id.equals(paper.providerId, ignoreCase = true)) {
                val refreshed = call { provider.get(paper.providerRecordId) }
                if (refreshed != null && refreshed.hasOpenAccessPdf() && refreshed.isExactRecordFor(paper)) {
                    return OpenAccessPdfLookup.Found(refreshed)
                }
                attempts++
                if (attempts >= MAX_LOOKUP_ATTEMPTS) return outcome()
            }

            if (ProviderCapability.DISCOVERY !in provider.descriptor.capabilities) continue
            val sort = if (SearchSort.RELEVANCE in provider.descriptor.supportedSorts) {
                SearchSort.RELEVANCE
            } else {
                provider.descriptor.supportedSorts.firstOrNull() ?: continue
            }
            for (identifier in supported) {
                if (attempts >= MAX_LOOKUP_ATTEMPTS) return outcome()
                val query = identifier.toExactQuery()
                val page = call {
                    provider.search(PaperSearchQuery(query, limit = EXACT_LOOKUP_LIMIT, sort = sort))
                }
                attempts++
                val match = page?.items?.firstOrNull { candidate ->
                    candidate.hasOpenAccessPdf() && candidate.isExactRecordFor(paper)
                }
                if (match != null) return OpenAccessPdfLookup.Found(match)
            }
        }
        return outcome()
    }

    private fun RemotePaper.hasOpenAccessPdf(): Boolean = manifestations.any { it.pdfUrl.isSafeHttpsPdfUrl() }

    private fun RemotePaper.isExactRecordFor(original: RemotePaper): Boolean =
        IdentityResolver.hasExactMatch(identifiers, original.identifiers) ||
            (providerId.equals(original.providerId, ignoreCase = true) && providerRecordId == original.providerRecordId)

    private fun PaperIdentifier.toExactQuery(): String = when (type) {
        IdentifierType.DOI -> "doi:${value.trim().lowercase(Locale.ROOT)}"
        IdentifierType.ARXIV -> "arxiv:${value.trim()}"
        IdentifierType.PMID -> "PMID:${value.trim()}"
        IdentifierType.PMCID -> "PMCID:${value.trim()}"
        IdentifierType.PROVIDER -> error("Provider identifiers are not exact cross-provider aliases")
    }

    private fun Exception.toLookupFailure(): OpenAccessPdfFailure = when (this) {
        is ProviderException.RateLimited -> OpenAccessPdfFailure.RATE_LIMITED
        is ProviderException.InvalidResponse -> OpenAccessPdfFailure.INVALID
        is ProviderException.Unavailable -> if (cause is IOException) OpenAccessPdfFailure.OFFLINE else OpenAccessPdfFailure.UNAVAILABLE
        is IOException -> OpenAccessPdfFailure.OFFLINE
        is IllegalArgumentException -> OpenAccessPdfFailure.INVALID
        else -> OpenAccessPdfFailure.UNAVAILABLE
    }

    private companion object {
        const val EXACT_LOOKUP_LIMIT = 5
        const val MAX_LOOKUP_ATTEMPTS = 12
    }
}
