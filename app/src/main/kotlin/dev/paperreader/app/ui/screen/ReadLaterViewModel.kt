package dev.paperreader.app.ui.screen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.paperreader.app.ui.model.PaperUi
import dev.paperreader.app.ui.model.toPaperUi
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.state.toLoadStateFlow
import dev.paperreader.logic.PaperReaderLogic
import dev.paperreader.logic.domain.ManifestationId
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.domain.repository.MoveReadLaterResult
import dev.paperreader.logic.domain.repository.ReadLaterDirection
import dev.paperreader.logic.domain.repository.RemoveFromReadLaterResult
import dev.paperreader.logic.task.DownloadedPaper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

internal class ReadLaterViewModel(
    private val logic: PaperReaderLogic,
) : ViewModel() {
    val uiState: StateFlow<LoadState<List<PaperUi>>> = logic.useCases.observeLibrary.subscribe()
        .map { papers ->
            papers.filter { it.readLaterPosition != null }
                .sortedBy { it.readLaterPosition }
                .map { it.toPaperUi() }
        }
        .flowOn(Dispatchers.Default)
        .toLoadStateFlow { it }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
            initialValue = LoadState.Loading,
        )

    suspend fun move(workId: String, direction: ReadLaterDirection): MoveReadLaterResult =
        logic.useCases.moveReadLater.await(WorkId(workId), direction)

    suspend fun remove(workId: String): RemoveFromReadLaterResult =
        logic.useCases.removeFromReadLater.await(WorkId(workId))

    suspend fun recordedPaper(manifestationId: String): DownloadedPaper? =
        logic.downloads.recordedPaper(ManifestationId(manifestationId))
}
