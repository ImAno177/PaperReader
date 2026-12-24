package dev.paperreader.logic.usecase

import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.LOCAL_PDF_SOURCE_ID
import dev.paperreader.logic.domain.LibraryPaper
import dev.paperreader.logic.domain.PaperIdentifier
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.domain.isSafeHttpsPdfUrl
import dev.paperreader.logic.domain.repository.LibraryRepository
import dev.paperreader.logic.provider.RemotePaper
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException

class RepairSavedPaper(
    private val repository: LibraryRepository,
    private val source: OpenAccessPdfSource,
) {
    private val settledMisses = ConcurrentHashMap.newKeySet<RepairKey>()

    suspend fun await(workId: WorkId): LibraryPaper? {
        val current = repository.get(workId) ?: return null
        if (!current.isProviderSourced()) return current
        if (current.manifestations.any { it.pdfUrl.isSafeHttpsPdfUrl() }) return current

        val seed = current.toLookupSeed() ?: return current
        val key = RepairKey(workId, seed.identifiers)
        if (key in settledMisses) return current
        when (val lookup = lookup(seed)) {
            is OpenAccessPdfLookup.Found -> repository.save(lookup.match)
            OpenAccessPdfLookup.NotFound -> settledMisses.add(key)
            OpenAccessPdfLookup.NoSource, is OpenAccessPdfLookup.Failed -> Unit
        }
        return repository.get(workId) ?: current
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
