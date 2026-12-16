package dev.paperreader.app.ui.screen

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.paperreader.app.download.DownloadWorkScheduler
import dev.paperreader.app.ui.model.PaperTitleUi
import dev.paperreader.app.ui.model.asTaskTitlesState
import dev.paperreader.app.ui.state.DownloadActionUiState
import dev.paperreader.app.ui.state.DownloadTaskActionController
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.state.toLoadStateFlow
import dev.paperreader.logic.PaperReaderLogic
import dev.paperreader.logic.task.PaperTask
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

@Immutable
data class DownloadQueueUiState(
    val tasks: LoadState<List<PaperTask>> = LoadState.Loading,
    val library: LoadState<List<PaperTitleUi>> = LoadState.Loading,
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
    val uiState: StateFlow<DownloadQueueUiState> = combine(
        logic.tasks.tasks.toLoadStateFlow { it },
        logic.useCases.observeLibrary.subscribeTaskTitles().asTaskTitlesState(viewModelScope),
        taskActionController.state,
    ) { tasks, library, actions ->
        DownloadQueueUiState(
            tasks = tasks,
            library = library,
            actions = actions,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
        initialValue = DownloadQueueUiState(),
    )

    fun onAction(action: DownloadQueueAction) {
        when (action) {
            is DownloadQueueAction.Cancel -> taskActionController.cancel(action.taskId)
            is DownloadQueueAction.Retry -> taskActionController.retry(action.taskId)
            is DownloadQueueAction.Remove -> taskActionController.remove(action.taskId)
        }
    }
}
