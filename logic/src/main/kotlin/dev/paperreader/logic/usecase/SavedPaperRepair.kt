package dev.paperreader.logic.usecase

import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.LOCAL_PDF_SOURCE_ID
import dev.paperreader.logic.domain.LibraryPaper
import dev.paperreader.logic.domain.PaperIdentifier
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.domain.isSafeHttpsPdfUrl
import dev.paperreader.logic.domain.repository.LibraryRepository
import dev.paperreader.logic.provider.RemotePaper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class RepairSavedPaper(
    private val repository: LibraryRepository,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val source: OpenAccessPdfSource,
) {
    private val settledMisses = BoundedLruSet<RepairKey>(SETTLED_MISS_CAPACITY)
    private val gate = Mutex()
    private val inFlight = HashMap<RepairKey, Flight>()

    suspend fun await(workId: WorkId): LibraryPaper? {
        claim(workId)?.await()
        return repository.get(workId)
    }

    suspend fun <T> exclusively(workId: WorkId, block: suspend () -> T): T = gate.withLock {
        inFlight.filterKeys { it.workId == workId }.values.forEach { it.deferred.cancel() }
        settledMisses.removeIf { it.workId == workId }
        block()
    }

    private suspend fun claim(workId: WorkId): Deferred<Unit>? = gate.withLock {
        val current = repository.get(workId) ?: return null
        if (!current.isProviderSourced() || current.hasSafePdf()) return null
        val seed = current.toLookupSeed() ?: return null
        val key = RepairKey(workId, seed.identifiers)
        if (settledMisses.contains(key)) return null
        inFlight[key]?.deferred?.takeIf { it.isActive }?.let { return it }
        val token = Any()
        val pending = scope.async(start = CoroutineStart.ATOMIC) {
            try {
                settle(key, seed)
            } finally {
                withContext(NonCancellable) {
                    gate.withLock {
                        if (inFlight[key]?.token === token) inFlight.remove(key)
                    }
                }
            }
        }
        inFlight[key] = Flight(token, pending)
        pending
    }

    private suspend fun settle(key: RepairKey, seed: RemotePaper) {
        when (val lookup = lookup(seed)) {
            is OpenAccessPdfLookup.Found -> gate.withLock {
                val current = repository.get(key.workId)
                if (current != null && !current.hasSafePdf()) repository.save(lookup.match)
            }
            OpenAccessPdfLookup.NotFound -> gate.withLock {
                if (repository.get(key.workId) != null) settledMisses.add(key)
            }
            OpenAccessPdfLookup.NoSource, is OpenAccessPdfLookup.Failed -> Unit
        }
    }

    private suspend fun lookup(seed: RemotePaper): OpenAccessPdfLookup = try {
        source.find(seed)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        OpenAccessPdfLookup.Failed(OpenAccessPdfFailure.UNAVAILABLE)
    }

    private class Flight(val token: Any, val deferred: Deferred<Unit>)

    private data class RepairKey(val workId: WorkId, val identifiers: Set<PaperIdentifier>)
}

private const val SETTLED_MISS_CAPACITY = 2048

private class BoundedLruSet<T>(private val capacity: Int) {
    private val entries = object : LinkedHashMap<T, Unit>(capacity, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<T, Unit>?): Boolean = size > capacity
    }

    @Synchronized
    fun contains(value: T): Boolean = entries[value] != null

    @Synchronized
    fun add(value: T) {
        entries[value] = Unit
    }

    @Synchronized
    fun removeIf(predicate: (T) -> Boolean) {
        entries.keys.removeAll(predicate)
    }
}

private fun LibraryPaper.hasSafePdf(): Boolean = manifestations.any { it.pdfUrl.isSafeHttpsPdfUrl() }

internal fun LibraryPaper.isProviderSourced(): Boolean =
    work.identifiers.any { it.type == IdentifierType.PROVIDER && !it.authority.isLocalSource() } ||
        manifestations.any { !it.sourceProvider.isLocalSource() }

internal fun LibraryPaper.toLookupSeed(): RemotePaper? {
    val identifiers = work.identifiers
    if (identifiers.isEmpty()) return null
    val providerIdentifier = identifiers.firstOrNull { it.type == IdentifierType.PROVIDER }
    return RemotePaper(
        providerId = providerIdentifier?.authority ?: REPAIR_PROVIDER_ID,
        providerRecordId = providerIdentifier?.value ?: identifiers.first().value,
        title = work.title,
        abstractText = work.abstractText,
        authors = work.authors,
        identifiers = identifiers,
        subjects = work.subjects,
        publishedDate = work.publishedDate,
        updatedAt = work.updatedAt,
    )
}

private fun String?.isLocalSource(): Boolean = LOCAL_SOURCE_IDS.any { it.equals(this, ignoreCase = true) }

private val LOCAL_SOURCE_IDS = setOf(LOCAL_PDF_SOURCE_ID, BIBLIOGRAPHY_IMPORT_PROVIDER)

private const val REPAIR_PROVIDER_ID = "paperreader"
