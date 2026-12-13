package dev.paperreader.app.ui.screen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.paperreader.app.download.DownloadWorkScheduler
import dev.paperreader.app.ui.SavedSearchActionController
import dev.paperreader.app.ui.SavedSearchActionUiState
import dev.paperreader.app.ui.model.PaperUi
import dev.paperreader.app.ui.model.toPaperUi
import dev.paperreader.app.ui.state.DownloadActionUiState
import dev.paperreader.app.ui.state.DownloadTaskActionController
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.state.asLoadState
import dev.paperreader.logic.PaperReaderLogic
import dev.paperreader.logic.domain.SavedSearchFeed
import dev.paperreader.logic.provider.ProviderManagerState
import dev.paperreader.logic.task.PaperTask
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class UpdatesUiState(
    val tasks: LoadState<List<PaperTask>> = LoadState.Loading,
    val library: LoadState<List<PaperUi>> = LoadState.Loading,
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
    private val mutableUiState = MutableStateFlow(UpdatesUiState())
    val uiState: StateFlow<UpdatesUiState> = mutableUiState.asStateFlow()

    init {
        viewModelScope.launch {
            logic.tasks.tasks
                .asLoadState(viewModelScope) { it }
                .collectLatest { tasks -> mutableUiState.update { it.copy(tasks = tasks) } }
        }
        viewModelScope.launch {
            logic.useCases.observeLibrary
                .subscribe()
                .asLoadState(viewModelScope) { papers -> papers.map { it.toPaperUi() } }
                .collectLatest { library -> mutableUiState.update { it.copy(library = library) } }
        }
        viewModelScope.launch {
            logic.providers.state.collectLatest { providers ->
                mutableUiState.update { it.copy(providers = providers) }
            }
        }
        viewModelScope.launch {
            savedSearchController.savedSearches.collectLatest { searches ->
                mutableUiState.update { it.copy(savedSearches = searches) }
            }
        }
        viewModelScope.launch {
            savedSearchController.savedSearchActions.collectLatest { actions ->
                mutableUiState.update { it.copy(savedSearchActions = actions) }
            }
        }
        viewModelScope.launch {
            taskActionController.state.collectLatest { actions ->
                mutableUiState.update { it.copy(downloadActions = actions) }
            }
        }
    }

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
