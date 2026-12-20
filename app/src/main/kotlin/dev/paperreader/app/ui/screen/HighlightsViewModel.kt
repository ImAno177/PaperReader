package dev.paperreader.app.ui.screen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.state.toLoadStateFlow
import dev.paperreader.logic.PaperReaderLogic
import dev.paperreader.logic.domain.LibraryAnnotation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

internal data class HighlightEntry(
    val workId: String,
    val annotationId: String,
    val paperTitle: String,
    val quote: String,
    val note: String?,
)

internal fun buildHighlightEntries(rows: List<LibraryAnnotation>): List<HighlightEntry> = rows
    .sortedWith(compareByDescending<LibraryAnnotation> { it.annotation.createdAt }.thenBy { it.annotation.id })
    .map { row ->
        HighlightEntry(
            workId = row.annotation.workId.value,
            annotationId = row.annotation.id,
            paperTitle = row.paperTitle,
            quote = row.annotation.quoteExact,
            note = row.annotation.note,
        )
    }

internal class HighlightsViewModel(
    logic: PaperReaderLogic,
) : ViewModel() {
    val uiState: StateFlow<LoadState<List<HighlightEntry>>> = logic.useCases.observeLibraryAnnotations.subscribe()
        .map(::buildHighlightEntries)
        .flowOn(Dispatchers.Default)
        .toLoadStateFlow { it }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
            initialValue = LoadState.Loading,
        )
}
