package dev.paperreader.app.ui.screen

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.paperreader.app.ui.model.LocalPdfImportUiState
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.state.toLoadStateFlow
import dev.paperreader.logic.PaperReaderLogic
import dev.paperreader.logic.provider.ProviderManagerState
import dev.paperreader.logic.task.PaperTask
import dev.paperreader.logic.task.TaskState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

@Immutable
data class MoreUiState(
    val savedPaperCount: LoadState<Int> = LoadState.Loading,
    val activeDownloadCount: LoadState<Int> = LoadState.Loading,
    val failedDownloadCount: LoadState<Int> = LoadState.Loading,
    val collectionCount: LoadState<Int> = LoadState.Loading,
    val providerReviewCount: Int = 0,
    val availableProviderCount: Int = 0,
    val installedProviderCount: Int = 0,
    val localPdfImportState: LocalPdfImportUiState = LocalPdfImportUiState.Idle,
) {
    internal fun withProviders(providers: ProviderManagerState): MoreUiState = copy(
        providerReviewCount = providers.untrusted.size + providers.orphaned.size,
        availableProviderCount = providers.available.size,
        installedProviderCount = providers.installed.size,
    )
}

sealed interface MoreAction {
    data class SetLocalPdfImportState(val state: LocalPdfImportUiState) : MoreAction
}

private data class MoreDataSnapshot(
    val savedPaperCount: LoadState<Int>,
    val taskSummary: LoadState<Pair<Int, Int>>,
    val collectionCount: LoadState<Int>,
    val providers: ProviderManagerState,
)

class MoreViewModel(
    logic: PaperReaderLogic,
) : ViewModel() {
    private val localPdfImportState = MutableStateFlow<LocalPdfImportUiState>(LocalPdfImportUiState.Idle)
    val uiState: StateFlow<MoreUiState> = combine(
        combine(
            logic.useCases.observeLibrary.subscribeCount().toLoadStateFlow { it },
            logic.tasks.tasks.toLoadStateFlow { tasks -> tasks.summary() },
            logic.useCases.observeCollections.subscribeCount().toLoadStateFlow { it },
            logic.providers.state,
        ) { savedPaperCount, taskSummary, collectionCount, providers ->
            MoreDataSnapshot(savedPaperCount, taskSummary, collectionCount, providers)
        },
        localPdfImportState,
    ) { data, importState ->
        MoreUiState(
            savedPaperCount = data.savedPaperCount,
            activeDownloadCount = data.taskSummary.map { it.first },
            failedDownloadCount = data.taskSummary.map { it.second },
            collectionCount = data.collectionCount,
            localPdfImportState = importState,
        ).withProviders(data.providers)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
        initialValue = MoreUiState(),
    )

    fun onAction(action: MoreAction) {
        when (action) {
            is MoreAction.SetLocalPdfImportState -> localPdfImportState.value = action.state
        }
    }
}

private fun List<PaperTask>.summary(): Pair<Int, Int> = count {
    it.state == TaskState.QUEUED || it.state == TaskState.RUNNING
} to count { it.state == TaskState.FAILED }

private fun <T> LoadState<T>.map(transform: (T) -> Int): LoadState<Int> = when (this) {
    LoadState.Loading -> LoadState.Loading
    LoadState.Failed -> LoadState.Failed
    is LoadState.Ready -> LoadState.Ready(transform(value))
}
