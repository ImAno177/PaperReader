package dev.paperreader.app.ui.screen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.paperreader.app.download.DownloadWorkScheduler
import dev.paperreader.app.ui.model.PaperUi
import dev.paperreader.app.ui.model.toPaperUi
import dev.paperreader.app.ui.state.DownloadActionUiState
import dev.paperreader.app.ui.state.DownloadTaskActionController
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.state.asLoadState
import dev.paperreader.logic.PaperReaderLogic
import dev.paperreader.logic.task.PaperTask
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DownloadQueueUiState(
    val tasks: LoadState<List<PaperTask>> = LoadState.Loading,
    val library: LoadState<List<PaperUi>> = LoadState.Loading,
    val actions: DownloadActionUiState = DownloadActionUiState(),
)

sealed interface DownloadQueueAction {
    data class Cancel(val taskId: String) : DownloadQueueAction
    data class Retry(val taskId: String) : DownloadQueueAction
    data class Remove(val taskId: String) : DownloadQueueAction
}

class DownloadQueueViewModel(
    logic: PaperReaderLogic,
    downloadWorkScheduler: DownloadWorkScheduler,
) : ViewModel() {
    private val taskActionController = DownloadTaskActionController(
        logic = logic,
        downloadWorkScheduler = downloadWorkScheduler,
        scope = viewModelScope,
    )
    private val mutableUiState = MutableStateFlow(DownloadQueueUiState())
    val uiState: StateFlow<DownloadQueueUiState> = mutableUiState.asStateFlow()

    init {
        viewModelScope.launch {
            logic.tasks.tasks.asLoadState(viewModelScope) { it }.collectLatest { tasks ->
                mutableUiState.update { it.copy(tasks = tasks) }
            }
        }
        viewModelScope.launch {
            logic.useCases.observeLibrary
                .subscribe()
                .asLoadState(viewModelScope) { papers -> papers.map { it.toPaperUi() } }
                .collectLatest { library -> mutableUiState.update { it.copy(library = library) } }
        }
        viewModelScope.launch {
            taskActionController.state.collectLatest { actions ->
                mutableUiState.update { it.copy(actions = actions) }
            }
        }
    }

    fun onAction(action: DownloadQueueAction) {
        when (action) {
            is DownloadQueueAction.Cancel -> taskActionController.cancel(action.taskId)
            is DownloadQueueAction.Retry -> taskActionController.retry(action.taskId)
            is DownloadQueueAction.Remove -> taskActionController.remove(action.taskId)
        }
    }
}
