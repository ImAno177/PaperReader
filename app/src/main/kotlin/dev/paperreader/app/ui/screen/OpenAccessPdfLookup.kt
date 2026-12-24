package dev.paperreader.app.ui.screen

import dev.paperreader.app.ui.model.PaperUi
import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.isSafeHttpsPdfUrl
import dev.paperreader.logic.provider.ProviderManagerState
import dev.paperreader.logic.provider.ProviderRole
import dev.paperreader.logic.usecase.OpenAccessPdfFailure
import dev.paperreader.logic.usecase.OpenAccessPdfResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface OpenAccessPdfUiState {
    data object Idle : OpenAccessPdfUiState
    data object Searching : OpenAccessPdfUiState
    data object Found : OpenAccessPdfUiState
    data object NotFound : OpenAccessPdfUiState
    data object NoSource : OpenAccessPdfUiState
    data class Failed(val failure: OpenAccessPdfFailure) : OpenAccessPdfUiState
}

data class OpenAccessPdfSection(
    val state: OpenAccessPdfUiState = OpenAccessPdfUiState.Idle,
    val lookupTypes: Set<IdentifierType> = emptySet(),
) {
    fun isVisibleFor(paper: PaperUi): Boolean =
        state != OpenAccessPdfUiState.Idle || paper.canFindOpenAccessPdf(lookupTypes)
}

private val LOOKUP_IDENTIFIER_TYPES = setOf(IdentifierType.DOI, IdentifierType.PMID)

internal fun PaperUi.canFindOpenAccessPdf(lookupTypes: Set<IdentifierType>): Boolean =
    manifestations.none { it.pdfUrl.isSafeHttpsPdfUrl() } &&
        identifiers.any { it.type in LOOKUP_IDENTIFIER_TYPES && it.type in lookupTypes }

internal fun providerLookupTypes(state: ProviderManagerState): Set<IdentifierType> =
    state.installed
        .filter { ProviderRole.CONTENT_SOURCE in it.descriptor.roles && it.descriptor.id !in state.disabledProviderIds }
        .flatMapTo(linkedSetOf()) { it.descriptor.identifierLookupTypes }
        .filterTo(linkedSetOf()) { it in LOOKUP_IDENTIFIER_TYPES }

internal fun OpenAccessPdfResult.toUiState(): OpenAccessPdfUiState = when (this) {
    OpenAccessPdfResult.Found, OpenAccessPdfResult.AlreadyAvailable -> OpenAccessPdfUiState.Found
    OpenAccessPdfResult.NotFound -> OpenAccessPdfUiState.NotFound
    OpenAccessPdfResult.NoSource -> OpenAccessPdfUiState.NoSource
    is OpenAccessPdfResult.Failed -> OpenAccessPdfUiState.Failed(failure)
}

internal class OpenAccessPdfLookupController(
    private val scope: CoroutineScope,
    private val find: suspend () -> OpenAccessPdfResult,
) {
    private val mutableState = MutableStateFlow<OpenAccessPdfUiState>(OpenAccessPdfUiState.Idle)
    val state: StateFlow<OpenAccessPdfUiState> = mutableState.asStateFlow()
    private var job: Job? = null

    fun start() {
        if (mutableState.value == OpenAccessPdfUiState.Searching) return
        mutableState.value = OpenAccessPdfUiState.Searching
        job = scope.launch {
            mutableState.value = try {
                find().toUiState()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                OpenAccessPdfUiState.Failed(OpenAccessPdfFailure.UNAVAILABLE)
            }
        }
    }
}
