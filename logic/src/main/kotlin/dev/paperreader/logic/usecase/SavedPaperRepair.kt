package dev.paperreader.logic.usecase

import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.LOCAL_PDF_SOURCE_ID
import dev.paperreader.logic.domain.LibraryPaper
import dev.paperreader.logic.domain.PaperIdentifier
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.domain.isSafeHttpsPdfUrl
import dev.paperreader.logic.domain.repository.LibraryRepository
import dev.paperreader.logic.provider.RemotePaper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async

class RepairSavedPaper(
    private val repository: LibraryRepository,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val source: OpenAccessPdfSource,
) {
    private val settledMisses = BoundedLruSet<RepairKey>(SETTLED_MISS_CAPACITY)
    private val lock = Any()
    private val inFlight = HashMap<RepairKey, Deferred<Unit>>()

    suspend fun await(workId: WorkId): LibraryPaper? {
        val current = repository.get(workId) ?: return null
        if (!current.isProviderSourced()) return current
        if (current.manifestations.any { it.pdfUrl.isSafeHttpsPdfUrl() }) return current

        val seed = current.toLookupSeed() ?: return current
        val pending = claim(RepairKey(workId, seed.identifiers), seed) ?: return current
        pending.await()
        return repository.get(workId) ?: current
    }

    fun forget(workId: WorkId) {
        settledMisses.removeIf { it.workId == workId }
    }

    private fun claim(key: RepairKey, seed: RemotePaper): Deferred<Unit>? {
        synchronized(lock) {
            if (settledMisses.contains(key)) return null
            inFlight[key]?.let { return it }
            val pending = scope.async(start = CoroutineStart.LAZY) {
                try {
                    settle(key, seed)
                } finally {
                    synchronized(lock) { inFlight.remove(key) }
                }
            }
            inFlight[key] = pending
            pending.start()
            return pending
        }
    }

    private suspend fun settle(key: RepairKey, seed: RemotePaper) {
        when (val lookup = lookup(seed)) {
            is OpenAccessPdfLookup.Found -> repository.save(lookup.match)
            OpenAccessPdfLookup.NotFound -> settledMisses.add(key)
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
