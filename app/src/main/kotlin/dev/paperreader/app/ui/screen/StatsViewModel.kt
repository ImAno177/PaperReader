package dev.paperreader.app.ui.screen

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.paperreader.app.ui.model.PaperCollectionUi
import dev.paperreader.app.ui.model.PaperUi
import dev.paperreader.app.ui.model.ReadingHistoryUi
import dev.paperreader.app.ui.model.toPaperCollectionUi
import dev.paperreader.app.ui.model.toPaperUi
import dev.paperreader.app.ui.model.toReadingHistoryUi
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.state.toLoadStateFlow
import dev.paperreader.logic.PaperReaderLogic
import dev.paperreader.logic.domain.SavedSearchFeed
import dev.paperreader.logic.task.PaperTask
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

@Immutable
data class StatsUiState(
    val library: LoadState<List<PaperUi>> = LoadState.Loading,
    val history: LoadState<List<ReadingHistoryUi>> = LoadState.Loading,
    val collections: LoadState<List<PaperCollectionUi>> = LoadState.Loading,
    val tasks: LoadState<List<PaperTask>> = LoadState.Loading,
    val savedSearches: LoadState<List<SavedSearchFeed>> = LoadState.Loading,
)

class StatsViewModel(
    logic: PaperReaderLogic,
) : ViewModel() {
    val uiState: StateFlow<StatsUiState> = combine(
        logic.useCases.observeLibrary.subscribe().toLoadStateFlow { papers -> papers.map { it.toPaperUi() } },
        logic.useCases.observeReadingHistory.subscribe().toLoadStateFlow { entries ->
            entries.map { it.toReadingHistoryUi() }
        },
        logic.useCases.observeCollections.subscribe().toLoadStateFlow { entries ->
            entries.map { it.toPaperCollectionUi() }
        },
        logic.tasks.tasks.toLoadStateFlow { it },
        logic.useCases.observeSavedSearches.subscribe().toLoadStateFlow { it },
    ) { library, history, collections, tasks, savedSearches ->
        StatsUiState(
            library = library,
            history = history,
            collections = collections,
            tasks = tasks,
            savedSearches = savedSearches,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
        initialValue = StatsUiState(),
    )
}
