package dev.paperreader.logic.usecase

import dev.paperreader.logic.domain.identity.IdentityResolver
import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.identity.IdentifierNormalizer
import dev.paperreader.logic.provider.PaperProvider
import dev.paperreader.logic.provider.PaperSearchQuery
import dev.paperreader.logic.provider.ProviderException
import dev.paperreader.logic.provider.ProviderPage
import dev.paperreader.logic.provider.ProviderManager
import dev.paperreader.logic.provider.ProviderCapability
import dev.paperreader.logic.provider.ProviderDescriptor
import dev.paperreader.logic.provider.ProviderRole
import dev.paperreader.logic.provider.MutableProviderManager
import dev.paperreader.logic.provider.RemotePaper
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow

sealed interface FederatedSearchEvent {
    data class Started(val providerIds: Set<String>) : FederatedSearchEvent {
        val providerCount: Int
            get() = providerIds.size
    }
    data class PageReceived(val providerId: String, val page: ProviderPage) : FederatedSearchEvent
    data class ProviderFailed(val providerId: String, val error: ProviderException) : FederatedSearchEvent
    data class Finished(val succeeded: Int, val failed: Int) : FederatedSearchEvent
}

class FederatedPaperSearch(private val providerManager: ProviderManager) {
    constructor(providers: Iterable<PaperProvider>) : this(MutableProviderManager(providers))

    fun search(query: PaperSearchQuery): Flow<FederatedSearchEvent> = channelFlow {
        val exactIdentifierType = query.text.exactIdentifierTypeOrNull()
        val providers = providerManager.getAll().filter { provider ->
            if (query.sort !in provider.descriptor.supportedSorts) {
                false
            } else if (exactIdentifierType == null) {
                provider.descriptor.supportsFreeTextDiscovery()
            } else {
                exactIdentifierType in provider.descriptor.identifierLookupTypes
            }
        }
        send(FederatedSearchEvent.Started(providers.map { it.descriptor.id }.toSet()))
        val succeeded = AtomicInteger()
        val failed = AtomicInteger()

        supervisorScope {
            providers.map { provider ->
                launch {
                    try {
                        val page = provider.search(query)
                        succeeded.incrementAndGet()
                        send(FederatedSearchEvent.PageReceived(provider.descriptor.id, page))
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: ProviderException) {
                        failed.incrementAndGet()
                        send(FederatedSearchEvent.ProviderFailed(provider.descriptor.id, error))
                    } catch (error: Exception) {
                        failed.incrementAndGet()
                        send(
                            FederatedSearchEvent.ProviderFailed(
                                provider.descriptor.id,
                                ProviderException.Unavailable(error),
                            ),
                        )
                    }
                }
            }.joinAll()
        }

        send(FederatedSearchEvent.Finished(succeeded.get(), failed.get()))
    }
}

private fun ProviderDescriptor.supportsFreeTextDiscovery(): Boolean =
    ProviderCapability.DISCOVERY in capabilities &&
        (ProviderRole.SEARCH_ENGINE in roles || ProviderRole.CONTENT_SOURCE in roles)

private val PMID_QUERY = Regex("(?i)^pmid:\\s*\\d+$")
private val PMCID_QUERY = Regex("(?i)^(?:pmcid:\\s*)?PMC\\d+$")

private fun String.exactIdentifierTypeOrNull(): IdentifierType? {
    val query = trim()
    if (query.startsWith("pm", ignoreCase = true)) {
        if (PMID_QUERY.matches(query)) return IdentifierType.PMID
        if (PMCID_QUERY.matches(query)) return IdentifierType.PMCID
    }
    if (runCatching { IdentifierNormalizer.doi(this) }.isSuccess) return IdentifierType.DOI
    if (runCatching { IdentifierNormalizer.arxiv(this) }.isSuccess) return IdentifierType.ARXIV
    return null
}

data class SearchResultCluster(val records: List<RemotePaper>) {
    init {
        require(records.isNotEmpty())
    }
}

object SearchResultClusterer {
    fun cluster(records: Iterable<RemotePaper>): List<SearchResultCluster> {
        val clusters = mutableListOf<Node>()
        val firstByKey = HashMap<String, Node>()
        val matches = ArrayList<Node>()
        records.forEachIndexed { index, record ->
            val node = Node(index, record)
            matches.clear()
            fun match(key: String) {
                val first = firstByKey.putIfAbsent(key, node) ?: return
                if (first !== node) matches.add(first.root())
            }

            match("provider:${record.providerId.lowercase()}:${record.providerRecordId}")
            for (identifier in record.identifiers) match(IdentityResolver.exactKey(identifier))
            if (matches.isEmpty()) {
                clusters.add(node)
            } else {
                matches.sortBy { it.order }
                val target = matches.first()
                target.append(node)
                for (other in matches) {
                    if (other !== target && other.isRoot) target.append(other)
                }
            }
        }
        return clusters.mapNotNull { if (it.isRoot) it.toCluster() else null }
    }

    private class Node(val order: Int, val record: RemotePaper) {
        private var parent = this
        private var last = this
        private var next: Node? = null

        val isRoot: Boolean get() = parent === this

        fun root(): Node {
            var node = this
            while (!node.isRoot) {
                node.parent = node.parent.parent
                node = node.parent
            }
            return node
        }

        fun append(other: Node) {
            last.next = other
            last = other.last
            other.parent = this
        }

        fun toCluster(): SearchResultCluster {
            if (next == null) return SearchResultCluster(listOf(record))
            val records = mutableListOf<RemotePaper>()
            var node: Node? = this
            while (node != null) {
                records.add(node.record)
                node = node.next
            }
            return SearchResultCluster(records)
        }
    }
}
