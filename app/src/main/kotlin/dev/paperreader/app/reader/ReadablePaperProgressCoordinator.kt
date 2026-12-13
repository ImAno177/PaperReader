package dev.paperreader.app.reader

import dev.paperreader.app.R
import dev.paperreader.logic.domain.ManifestationId
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.reader.ReadablePaperDocument
import dev.paperreader.logic.reader.ReadablePaperFailure
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal fun readableFailureMessageRes(reason: ReadablePaperFailure): Int = when (reason) {
    ReadablePaperFailure.PAPER_NOT_FOUND -> R.string.readable_reader_paper_missing
    ReadablePaperFailure.MANIFESTATION_NOT_FOUND -> R.string.readable_reader_manifestation_missing
    ReadablePaperFailure.UNSUPPORTED_SOURCE -> R.string.readable_reader_unsupported
    ReadablePaperFailure.UNVERSIONED_SOURCE -> R.string.readable_reader_unversioned
    ReadablePaperFailure.SOURCE_NOT_FOUND -> R.string.readable_reader_source_missing
    ReadablePaperFailure.RATE_LIMITED -> R.string.readable_reader_rate_limited
    ReadablePaperFailure.OFFLINE_OR_UNAVAILABLE -> R.string.readable_reader_offline
    ReadablePaperFailure.RESPONSE_TOO_LARGE -> R.string.readable_reader_too_large
    ReadablePaperFailure.INVALID_RESPONSE -> R.string.readable_reader_invalid
}

internal class ReadablePaperProgressCoordinator(
    private val persistence: ReaderStatePersistence,
    private val scope: CoroutineScope,
    private val workId: WorkId,
    private val manifestationId: ManifestationId,
) {
    private var progressSaveJob: Job? = null

    suspend fun prepareOpen(document: ReadablePaperDocument): Double? =
        persistence.open(
            restore = { existing ->
                restorableReadableProgress(
                    existing,
                    manifestationId,
                    document.documentSha256,
                )
            },
            stateForOpen = { existing, now ->
                readableStateForOpen(
                    existing,
                    workId,
                    manifestationId,
                    document.documentSha256,
                    now,
                )
            },
        )

    fun scheduleProgressSave(document: ReadablePaperDocument, progression: Double) {
        progressSaveJob?.cancel()
        progressSaveJob = scope.launch {
            delay(PROGRESS_SAVE_DEBOUNCE_MILLIS)
            persistence.persist { existing, now ->
                readableStateForProgress(
                    existing,
                    workId,
                    manifestationId,
                    document.documentSha256,
                    progression,
                    now,
                )
            }
        }
    }

    fun flush(
        document: ReadablePaperDocument?,
        progression: Double?,
        sessionDuration: Duration?,
    ) {
        progressSaveJob?.cancel()
        persistence.flush(
            stateForUpdate = if (document != null && progression != null) {
                { existing, now ->
                    readableStateForProgress(
                        existing,
                        workId,
                        manifestationId,
                        document.documentSha256,
                        progression,
                        now,
                    )
                }
            } else {
                null
            },
            sessionDuration = sessionDuration,
        )
    }

    fun cancel() {
        progressSaveJob?.cancel()
    }

    private companion object {
        const val PROGRESS_SAVE_DEBOUNCE_MILLIS = 750L
    }
}
