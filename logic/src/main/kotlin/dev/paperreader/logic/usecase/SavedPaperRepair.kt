package dev.paperreader.logic.usecase

import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.LibraryPaper
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.domain.isSafeHttpsPdfUrl
import dev.paperreader.logic.domain.repository.LibraryRepository
import dev.paperreader.logic.provider.RemotePaper
import kotlinx.coroutines.CancellationException

class RepairSavedPaper(
    private val repository: LibraryRepository,
    private val enricher: SavedPaperEnricher,
) {
    suspend fun await(workId: WorkId): LibraryPaper? {
        val current = repository.get(workId) ?: return null
        if (current.manifestations.any { it.pdfUrl.isSafeHttpsPdfUrl() }) return current

        val seed = current.toLookupSeed() ?: return current
        val enriched = try {
            enricher.enrich(seed)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            listOf(seed)
        }
        enriched.filter { it.manifestations.isNotEmpty() }.forEach { repository.save(it) }
        return repository.get(workId) ?: current
    }
}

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

private const val REPAIR_PROVIDER_ID = "paperreader"
