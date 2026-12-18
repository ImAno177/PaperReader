package dev.paperreader.app.ui.screen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.paperreader.app.ui.model.PaperStatsSnapshot
import dev.paperreader.app.ui.model.buildStatsSnapshot
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.state.toLoadStateFlow
import dev.paperreader.logic.PaperReaderLogic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

class StatsViewModel(
    logic: PaperReaderLogic,
) : ViewModel() {
    val uiState: StateFlow<LoadState<PaperStatsSnapshot>> = logic.useCases.observeLibraryStats.subscribe()
        .map(::buildStatsSnapshot)
        .flowOn(Dispatchers.Default)
        .toLoadStateFlow { it }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
            initialValue = LoadState.Loading,
        )
}
