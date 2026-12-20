package dev.paperreader.app.ui.screen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.paperreader.app.ui.model.PaperStatsSnapshot
import dev.paperreader.app.ui.model.buildStatsSnapshot
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.state.toLoadStateFlow
import dev.paperreader.logic.PaperReaderLogic
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

class StatsViewModel(
    logic: PaperReaderLogic,
) : ViewModel() {
    val uiState: StateFlow<LoadState<PaperStatsSnapshot>> = combine(
        logic.useCases.observeLibraryStats.subscribe(),
        logic.useCases.observeReadingDays.subscribe(LocalDate.ofEpochDay(0)),
        currentDates(),
    ) { stats, readingDays, today -> buildStatsSnapshot(stats, readingDays, today) }
        .flowOn(Dispatchers.Default)
        .toLoadStateFlow { it }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
            initialValue = LoadState.Loading,
        )
}

private fun currentDates(): Flow<LocalDate> = flow {
    while (true) {
        val now = ZonedDateTime.now()
        emit(now.toLocalDate())
        val nextMidnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
        delay(Duration.between(now, nextMidnight).toMillis() + 1_000)
    }
}
