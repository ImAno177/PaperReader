package dev.paperreader.logic.usecase

import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.domain.isSafeHttpsPdfUrl
import dev.paperreader.logic.domain.repository.LibraryRepository
import dev.paperreader.logic.provider.RemotePaper

enum class OpenAccessPdfFailure {
    OFFLINE,
    RATE_LIMITED,
    UNAVAILABLE,
    INVALID,
}

sealed interface OpenAccessPdfLookup {
    data class Found(val match: RemotePaper) : OpenAccessPdfLookup
    data object NotFound : OpenAccessPdfLookup
    data object NoSource : OpenAccessPdfLookup
    data class Failed(val failure: OpenAccessPdfFailure) : OpenAccessPdfLookup
}

fun interface OpenAccessPdfSource {
    suspend fun find(paper: RemotePaper): OpenAccessPdfLookup
}

sealed interface OpenAccessPdfResult {
    data object Found : OpenAccessPdfResult
    data object AlreadyAvailable : OpenAccessPdfResult
    data object NotFound : OpenAccessPdfResult
    data object NoSource : OpenAccessPdfResult
    data class Failed(val failure: OpenAccessPdfFailure) : OpenAccessPdfResult
}

class FindOpenAccessPdf(
    private val repository: LibraryRepository,
    private val source: OpenAccessPdfSource,
) {
    suspend fun await(workId: WorkId): OpenAccessPdfResult {
        val current = repository.get(workId) ?: return OpenAccessPdfResult.NotFound
        if (current.manifestations.any { it.pdfUrl.isSafeHttpsPdfUrl() }) return OpenAccessPdfResult.AlreadyAvailable
        val seed = current.toLookupSeed() ?: return OpenAccessPdfResult.NoSource
        return when (val lookup = source.find(seed)) {
            is OpenAccessPdfLookup.Found -> {
                repository.save(lookup.match)
                OpenAccessPdfResult.Found
            }
            OpenAccessPdfLookup.NotFound -> OpenAccessPdfResult.NotFound
            OpenAccessPdfLookup.NoSource -> OpenAccessPdfResult.NoSource
            is OpenAccessPdfLookup.Failed -> OpenAccessPdfResult.Failed(lookup.failure)
        }
    }
}
