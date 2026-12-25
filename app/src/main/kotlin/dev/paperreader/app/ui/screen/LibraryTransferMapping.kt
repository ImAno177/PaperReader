package dev.paperreader.app.ui.screen

import dev.paperreader.app.ui.model.BibliographyImportReportUi
import dev.paperreader.app.ui.model.BibliographyPreviewUi
import dev.paperreader.app.ui.model.LibraryArchivePreviewUi
import dev.paperreader.app.ui.model.LibraryArchiveRestoreReportUi
import dev.paperreader.app.ui.model.LibraryTransferConflictUi
import dev.paperreader.app.ui.model.LibraryTransferFailure
import dev.paperreader.app.ui.model.LibraryTransferUiState
import dev.paperreader.logic.backup.LibraryArchiveException
import dev.paperreader.logic.backup.LibraryArchiveFailure
import dev.paperreader.logic.backup.LibraryRestoreCandidate
import dev.paperreader.logic.backup.LibraryRestoreReport
import dev.paperreader.logic.interop.BibliographyFormat
import dev.paperreader.logic.interop.MAX_BIBLIOGRAPHY_INPUT_BYTES
import dev.paperreader.logic.usecase.BibliographyImportDisposition
import dev.paperreader.logic.usecase.BibliographyImportPreview
import dev.paperreader.logic.usecase.BibliographyImportReport
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal fun mapTransferFailure(failure: Exception, fallback: LibraryTransferFailure): LibraryTransferFailure = when (failure) {
    is BibliographyInputTooLargeException -> LibraryTransferFailure.FILE_TOO_LARGE
    is IncompleteFileWriteException -> LibraryTransferFailure.INCOMPLETE_FILE_MAY_REMAIN
    is LibraryArchiveException -> when (failure.reason) {
        LibraryArchiveFailure.LIMIT_EXCEEDED -> LibraryTransferFailure.FILE_TOO_LARGE
        LibraryArchiveFailure.FILE_UNAVAILABLE -> LibraryTransferFailure.FILE_UNAVAILABLE
        LibraryArchiveFailure.INVALID_ARCHIVE -> LibraryTransferFailure.INVALID_OR_UNSUPPORTED
        LibraryArchiveFailure.EXPORT_FAILED -> LibraryTransferFailure.EXPORT_FAILED
        LibraryArchiveFailure.RESTORE_FAILED -> LibraryTransferFailure.RESTORE_FAILED
    }
    is IOException -> LibraryTransferFailure.FILE_UNAVAILABLE
    is IllegalArgumentException -> if (failure.message?.contains("size limit", ignoreCase = true) == true) {
        LibraryTransferFailure.FILE_TOO_LARGE
    } else {
        fallback
    }
    else -> fallback
}

internal fun LibraryRestoreCandidate.toUiState() = LibraryTransferUiState.LibraryPreview(
    value = LibraryArchivePreviewUi(
        createdAt = metadata.createdAt,
        works = metadata.summary.works,
        collections = metadata.summary.collections,
        manifestations = metadata.summary.manifestations,
        readingStates = metadata.summary.readingStates,
        bookmarks = metadata.summary.bookmarks,
        annotations = metadata.summary.annotations,
        historyEntries = metadata.summary.history,
        savedSearches = metadata.summary.savedSearches,
        savedSearchHits = metadata.summary.savedSearchHits,
        newWorks = metadata.newWorks,
        mergedWorks = metadata.mergedWorks,
        skippedWorks = metadata.skippedWorks,
        conflicts = metadata.conflicts.map { LibraryTransferConflictUi(it.code, it.detail) },
        missingProviders = metadata.missingProviders.sorted(),
        dormantReadingStates = metadata.dormantReadingStates,
        dormantBookmarks = metadata.dormantBookmarks,
        dormantAnnotations = metadata.dormantAnnotations,
        skippedRecords = metadata.skippedRecords,
        documents = documents,
        documentBytes = documentBytes,
        conflictingDocuments = conflictingDocuments,
    ),
)

internal fun LibraryRestoreReport.toUi() = LibraryArchiveRestoreReportUi(
    appliedWorks = metadata.appliedWorks,
    skippedWorks = metadata.skippedWorks,
    appliedBookmarks = metadata.appliedBookmarks,
    appliedAnnotations = metadata.appliedAnnotations,
    appliedSavedSearches = metadata.appliedSavedSearches,
    appliedSavedSearchHits = metadata.appliedSavedSearchHits,
    skippedRecords = metadata.skippedRecords,
    restoredDocuments = restoredDocuments,
    skippedDocuments = skippedDocuments,
    skippedTags = metadata.preview.conflicts.count { it.code == TAG_LIMIT_ISSUE_CODE },
)

internal fun BibliographyImportPreview.toUiState() = LibraryTransferUiState.BibliographyPreview(
    value = BibliographyPreviewUi(
        format = format,
        records = candidates.size,
        newRecords = candidates.count { it.disposition == BibliographyImportDisposition.NEW },
        exactMatches = candidates.count { it.disposition == BibliographyImportDisposition.EXACT_MATCH },
        ambiguousRecords = candidates.count { it.disposition == BibliographyImportDisposition.AMBIGUOUS },
        ambiguousExamples = candidates.asSequence()
            .filter { it.disposition == BibliographyImportDisposition.AMBIGUOUS }
            .map { candidate ->
                val title = candidate.entry.title
                if (title.length <= BIBLIOGRAPHY_TITLE_PREVIEW_LIMIT) title
                else title.take(BIBLIOGRAPHY_TITLE_PREVIEW_LIMIT - 1) + "…"
            }
            .take(3)
            .toList(),
        partialDatePrecisionLoss = partialDatePrecisionLossIndices.size,
        error = error?.code,
    ),
)

internal fun BibliographyImportReport.toUi(format: BibliographyFormat) = BibliographyImportReportUi(
    format = format,
    imported = importedCount,
    merged = mergedCount,
    skipped = skippedCount,
    partialDatePrecisionLoss = partialDatePrecisionLossIndices.size,
)

internal class IncompleteFileWriteException(cause: Exception) : IOException(cause)

internal class BibliographyInputTooLargeException : IOException("Bibliography input exceeds its size limit")

internal const val TAG_LIMIT_ISSUE_CODE = "tag_limit_reached"
private const val BIBLIOGRAPHY_TITLE_PREVIEW_LIMIT = 180

internal suspend fun readBibliographyBounded(input: InputStream): ByteArray {
    val output = ByteArrayOutputStream(minOf(DEFAULT_BUFFER_SIZE, MAX_BIBLIOGRAPHY_INPUT_BYTES))
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var total = 0
    while (true) {
        currentCoroutineContext().ensureActive()
        val read = input.read(buffer)
        if (read == -1) break
        if (read == 0) throw IOException("The selected bibliography returned an empty read")
        if (total > MAX_BIBLIOGRAPHY_INPUT_BYTES - read) throw BibliographyInputTooLargeException()
        output.write(buffer, 0, read)
        total += read
    }
    return output.toByteArray()
}
