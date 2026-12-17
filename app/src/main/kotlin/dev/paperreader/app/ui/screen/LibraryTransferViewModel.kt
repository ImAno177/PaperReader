package dev.paperreader.app.ui.screen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.paperreader.app.ui.model.LibraryTransferFailure
import dev.paperreader.app.ui.model.LibraryTransferOperation
import dev.paperreader.app.ui.model.LibraryTransferUiState
import dev.paperreader.app.ui.model.canStartOperation
import dev.paperreader.app.ui.model.isBusy
import dev.paperreader.logic.PaperReaderLogic
import dev.paperreader.logic.interop.BibliographyFormat
import dev.paperreader.logic.usecase.BibliographyImportPreview
import java.io.InputStream
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.util.concurrent.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LibraryTransferViewModel(
    private val logic: PaperReaderLogic,
) : ViewModel() {
    private val mutableUiState = MutableStateFlow<LibraryTransferUiState>(LibraryTransferUiState.Recovering)
    val uiState: StateFlow<LibraryTransferUiState> = mutableUiState.asStateFlow()

    private val operationLock = Any()
    private var operationRunning = false
    private var recoveryJob: kotlinx.coroutines.Job? = null
    private var pendingRestoreToken: String? = null
    private var pendingBibliographyPreview: BibliographyImportPreview? = null

    init {
        synchronized(operationLock) {
            operationRunning = true
            mutableUiState.value = LibraryTransferUiState.Recovering
        }
        recoveryJob = viewModelScope.launch {
            try {
                val candidate = logic.archives.recoverPendingRestore()
                pendingRestoreToken = candidate?.token
                mutableUiState.value = candidate?.toUiState() ?: LibraryTransferUiState.Idle
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                mutableUiState.value = LibraryTransferUiState.Failed(
                    LibraryTransferOperation.LIBRARY_IMPORT,
                    mapTransferFailure(failure, LibraryTransferFailure.INVALID_OR_UNSUPPORTED),
                )
            } finally {
                finishOperation()
            }
        }
    }
    fun exportLibrary(open: () -> OutputStream) {
        startOperation(
            initialState = LibraryTransferUiState.ExportingLibrary,
            fallbackOperation = LibraryTransferOperation.LIBRARY_EXPORT,
            fallbackReason = LibraryTransferFailure.EXPORT_FAILED,
        ) {
            var prepared: dev.paperreader.logic.backup.PreparedLibraryArchive? = null
            try {
                val archive = logic.archives.prepareExport()
                prepared = archive
                writeTransferFile { open().use { output -> logic.archives.writeExport(archive.token, output) } }
                LibraryTransferUiState.LibraryExported(
                    papers = archive.summary.works,
                    documents = archive.documents,
                    documentBytes = archive.documentBytes,
                    skippedDocuments = archive.skippedDocuments,
                )
            } finally {
                prepared?.let { archive ->
                    withContext(NonCancellable) {
                        runCatching { logic.archives.discard(archive.token) }
                    }
                }
            }
        }
    }
    fun exportBibliography(format: BibliographyFormat, open: () -> OutputStream) {
        startOperation(
            initialState = LibraryTransferUiState.ExportingBibliography(format),
            fallbackOperation = LibraryTransferOperation.BIBLIOGRAPHY_EXPORT,
            fallbackReason = LibraryTransferFailure.EXPORT_FAILED,
        ) {
            val text = logic.useCases.exportBibliography.export(format)
            writeTransferFile { OutputStreamWriter(open(), StandardCharsets.UTF_8).use { it.write(text) } }
            LibraryTransferUiState.BibliographyExported(format)
        }
    }

    fun exportNotes(open: () -> OutputStream) {
        startOperation(
            initialState = LibraryTransferUiState.ExportingNotes,
            fallbackOperation = LibraryTransferOperation.NOTES_EXPORT,
            fallbackReason = LibraryTransferFailure.EXPORT_FAILED,
        ) {
            val markdown = logic.useCases.exportNotesMarkdown()
            writeTransferFile { OutputStreamWriter(open(), StandardCharsets.UTF_8).use { it.write(markdown) } }
            LibraryTransferUiState.NotesExported
        }
    }

    fun inspectLibrary(open: () -> InputStream) {
        startOperation(
            initialState = LibraryTransferUiState.InspectingLibrary,
            fallbackOperation = LibraryTransferOperation.LIBRARY_IMPORT,
            fallbackReason = LibraryTransferFailure.INVALID_OR_UNSUPPORTED,
        ) {
            val candidate = withContext(Dispatchers.IO) {
                open().use { input -> logic.archives.prepareRestore(input) }
            }
            pendingRestoreToken = candidate.token
            candidate.toUiState()
        }
    }

    fun inspectBibliography(format: BibliographyFormat, open: () -> InputStream) {
        startOperation(
            initialState = LibraryTransferUiState.InspectingBibliography(format),
            fallbackOperation = LibraryTransferOperation.BIBLIOGRAPHY_IMPORT,
            fallbackReason = LibraryTransferFailure.INVALID_OR_UNSUPPORTED,
        ) {
            val bytes = withContext(Dispatchers.IO) {
                open().use { input -> readBibliographyBounded(input) }
            }
            val preview = logic.useCases.previewBibliographyImport.preview(format, bytes)
            pendingBibliographyPreview = preview
            preview.toUiState()
        }
    }

    fun confirm() {
        when (val state = mutableUiState.value) {
            is LibraryTransferUiState.LibraryPreview -> confirmRestore(state)
            is LibraryTransferUiState.BibliographyPreview -> confirmBibliographyImport(state)
            else -> Unit
        }
    }

    fun dismiss() {
        when (val state = mutableUiState.value) {
            is LibraryTransferUiState.LibraryPreview -> discardRestorePreview(state)
            is LibraryTransferUiState.BibliographyPreview -> {
                if (tryStartFromPreview(state)) {
                    pendingBibliographyPreview = null
                    mutableUiState.value = LibraryTransferUiState.Idle
                    finishOperation()
                }
            }
            else -> {
                synchronized(operationLock) {
                    if (operationRunning || mutableUiState.value.isBusy) return
                    pendingBibliographyPreview = null
                    mutableUiState.value = LibraryTransferUiState.Idle
                }
            }
        }
    }

    private fun confirmRestore(state: LibraryTransferUiState.LibraryPreview) {
        val token = pendingRestoreToken ?: return
        if (!tryStartFromPreview(state)) return
        mutableUiState.value = LibraryTransferUiState.RestoringLibrary(state.value)
        viewModelScope.launch {
            try {
                val report = logic.archives.restore(token)
                pendingRestoreToken = null
                mutableUiState.value = LibraryTransferUiState.LibraryRestored(report.toUi())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                mutableUiState.value = state.copy(restoreFailure = mapTransferFailure(failure, LibraryTransferFailure.RESTORE_FAILED))
            } finally {
                finishOperation()
            }
        }
    }

    private fun confirmBibliographyImport(state: LibraryTransferUiState.BibliographyPreview) {
        val preview = pendingBibliographyPreview ?: return
        if (state.value.error != null || state.value.records == 0 || !tryStartFromPreview(state)) return
        mutableUiState.value = LibraryTransferUiState.ImportingBibliography(state.value)
        viewModelScope.launch {
            try {
                val report = logic.useCases.importBibliography.import(preview)
                if (report.error != null) {
                    mutableUiState.value = state.copy(importFailure = LibraryTransferFailure.IMPORT_FAILED)
                } else {
                    pendingBibliographyPreview = null
                    mutableUiState.value = LibraryTransferUiState.BibliographyImported(report.toUi(state.value.format))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableUiState.value = state.copy(importFailure = LibraryTransferFailure.IMPORT_FAILED_MAY_BE_PARTIAL)
            } finally {
                finishOperation()
            }
        }
    }

    private fun discardRestorePreview(state: LibraryTransferUiState.LibraryPreview) {
        val token = pendingRestoreToken
        if (token == null || !tryStartFromPreview(state)) return
        mutableUiState.value = LibraryTransferUiState.DiscardingLibraryPreview
        viewModelScope.launch {
            try {
                logic.archives.discard(token)
                pendingRestoreToken = null
                mutableUiState.value = LibraryTransferUiState.Idle
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableUiState.value = state.copy(discardFailed = true)
            } finally {
                finishOperation()
            }
        }
    }

    private fun startOperation(
        initialState: LibraryTransferUiState,
        fallbackOperation: LibraryTransferOperation,
        fallbackReason: LibraryTransferFailure,
        operation: suspend () -> LibraryTransferUiState,
    ) {
        if (mutableUiState.value == LibraryTransferUiState.Recovering) {
            viewModelScope.launch {
                recoveryJob?.join()
                startOperation(initialState, fallbackOperation, fallbackReason, operation)
            }
            return
        }
        synchronized(operationLock) {
            if (operationRunning || mutableUiState.value.isBusy || !mutableUiState.value.canStartOperation) return
            operationRunning = true
            mutableUiState.value = initialState
        }
        viewModelScope.launch {
            try {
                mutableUiState.value = operation()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                mutableUiState.value = LibraryTransferUiState.Failed(
                    fallbackOperation,
                    mapTransferFailure(failure, fallbackReason),
                )
            } finally {
                finishOperation()
            }
        }
    }

    private fun tryStartFromPreview(expected: LibraryTransferUiState): Boolean = synchronized(operationLock) {
        if (operationRunning || mutableUiState.value != expected) return@synchronized false
        operationRunning = true
        true
    }

    private fun finishOperation() {
        synchronized(operationLock) { operationRunning = false }
    }

    private suspend fun writeTransferFile(write: suspend () -> Unit) {
        try {
            withContext(Dispatchers.IO) { write() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            throw IncompleteFileWriteException(failure)
        }
    }
}
