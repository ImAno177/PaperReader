package dev.paperreader.app.ui.screen

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.paperreader.app.download.DownloadWorkScheduler
import dev.paperreader.app.ui.SavedSearchActionController
import dev.paperreader.app.ui.SavedSearchActionUiState
import dev.paperreader.app.ui.model.PaperTitleUi
import dev.paperreader.app.ui.model.asTaskTitlesState
import dev.paperreader.app.ui.state.DownloadActionUiState
import dev.paperreader.app.ui.state.DownloadTaskActionController
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.state.toLoadStateFlow
import dev.paperreader.logic.PaperReaderLogic
import dev.paperreader.logic.domain.SavedSearchFeed
import dev.paperreader.logic.provider.ProviderManagerState
import dev.paperreader.logic.task.PaperTask
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

@Immutable
data class UpdatesUiState(
    val tasks: LoadState<List<PaperTask>> = LoadState.Loading,
    val library: LoadState<List<PaperTitleUi>> = LoadState.Loading,
    val providers: ProviderManagerState = ProviderManagerState(),
    val savedSearches: LoadState<List<SavedSearchFeed>> = LoadState.Loading,
    val savedSearchActions: SavedSearchActionUiState = SavedSearchActionUiState(),
    val downloadActions: DownloadActionUiState = DownloadActionUiState(),
)

sealed interface UpdatesAction {
    data class RefreshSearch(val searchId: String) : UpdatesAction
    data class DeleteSearch(val searchId: String) : UpdatesAction
    data class MarkHitRead(val hitId: String) : UpdatesAction
    data class SaveHit(val hitId: String) : UpdatesAction
    data class CancelTask(val taskId: String) : UpdatesAction
    data class RetryTask(val taskId: String) : UpdatesAction
    data class RemoveTask(val taskId: String) : UpdatesAction
}

class UpdatesViewModel(
    logic: PaperReaderLogic,
    downloadWorkScheduler: DownloadWorkScheduler,
) : ViewModel() {
    private val savedSearchController = SavedSearchActionController(
        logic = logic,
        scope = viewModelScope,
        providers = logic.providers.state,
    )
    private val taskActionController = DownloadTaskActionController(
        logic = logic,
        downloadWorkScheduler = downloadWorkScheduler,
        scope = viewModelScope,
    )
    val uiState: StateFlow<UpdatesUiState> = combine(
        combine(
            logic.tasks.tasks.toLoadStateFlow { it },
            logic.useCases.observeLibrary.subscribeTaskTitles().asTaskTitlesState(viewModelScope),
            logic.providers.state,
        ) { tasks, library, providers ->
            Triple(tasks, library, providers)
        },
        combine(
            savedSearchController.savedSearches,
            savedSearchController.savedSearchActions,
            taskActionController.state,
        ) { searches, searchActions, downloadActions ->
            Triple(searches, searchActions, downloadActions)
        },
    ) { (tasks, library, providers), (searches, searchActions, downloadActions) ->
        UpdatesUiState(
            tasks = tasks,
            library = library,
            providers = providers,
            savedSearches = searches,
            savedSearchActions = searchActions,
            downloadActions = downloadActions,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
        initialValue = UpdatesUiState(),
    )

    fun onAction(action: UpdatesAction) {
        when (action) {
            is UpdatesAction.RefreshSearch -> savedSearchController.refreshSavedSearch(action.searchId)
            is UpdatesAction.DeleteSearch -> savedSearchController.deleteSavedSearch(action.searchId)
            is UpdatesAction.MarkHitRead -> savedSearchController.markSavedSearchHitRead(action.hitId)
            is UpdatesAction.SaveHit -> savedSearchController.saveSavedSearchHit(action.hitId)
            is UpdatesAction.CancelTask -> taskActionController.cancel(action.taskId)
            is UpdatesAction.RetryTask -> taskActionController.retry(action.taskId)
            is UpdatesAction.RemoveTask -> taskActionController.remove(action.taskId)
        }
    }
}
