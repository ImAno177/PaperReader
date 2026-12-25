package dev.paperreader.app.ui.screen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.paperreader.app.settings.PaperReaderPreferences
import dev.paperreader.app.ui.model.LibraryLayout
import dev.paperreader.app.ui.model.LibrarySortOrder
import dev.paperreader.app.ui.model.LibraryStatusFilter
import dev.paperreader.app.ui.model.LibraryResultsCache
import dev.paperreader.app.ui.model.PaperUi
import dev.paperreader.app.ui.model.toPaperCollectionUi
import dev.paperreader.app.ui.model.asLibraryState
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.state.toLoadStateFlow
import dev.paperreader.logic.PaperReaderLogic
import dev.paperreader.logic.domain.ManifestationId
import dev.paperreader.logic.task.DownloadedPaper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private data class LibraryFilterState(
    val query: String = "",
    val statusFilter: LibraryStatusFilter = LibraryStatusFilter.ALL,
    val selectedCollectionId: Long? = null,
    val selectedTagIds: Set<Long> = emptySet(),
    val sortOrder: LibrarySortOrder = LibrarySortOrder.RECENTLY_SAVED,
)

class LibraryViewModel(
    private val logic: PaperReaderLogic,
    private val preferences: PaperReaderPreferences,
) : ViewModel() {
    private val mutableFilters = MutableStateFlow(LibraryFilterState())
    private var tagIdsSource: List<PaperUi>? = null
    private var tagIds: Set<Long> = emptySet()
    val resultsCache = LibraryResultsCache()
    val uiState: StateFlow<LibraryUiState> = combine(
        logic.useCases.observeLibrary.subscribe()
            .asLibraryState(logic.useCases.observeLibraryHighlightText.subscribe(), viewModelScope),
        logic.useCases.observeCollections.subscribe().toLoadStateFlow { collections ->
            collections.map { it.toPaperCollectionUi() }
        },
        preferences.libraryLayout,
        mutableFilters,
    ) { papers, collections, layout, filters ->
        val selectedId = filters.selectedCollectionId?.takeUnless { id ->
            collections is LoadState.Ready && collections.value.none { it.id == id }
        }
        if (selectedId != filters.selectedCollectionId) {
            mutableFilters.update { current ->
                if (current.selectedCollectionId == filters.selectedCollectionId) {
                    current.copy(selectedCollectionId = null)
                } else {
                    current
                }
            }
        }
        val availableTagIds = (papers as? LoadState.Ready)?.value?.let(::availableTagIds)
        LibraryUiState(
            papers = papers,
            collections = collections,
            layout = layout,
            query = filters.query,
            statusFilter = filters.statusFilter,
            selectedCollectionId = selectedId,
            selectedTagIds = availableTagIds?.let { available -> filters.selectedTagIds.intersect(available) }
                ?: filters.selectedTagIds,
            sortOrder = filters.sortOrder,
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
        initialValue = LibraryUiState(),
    )

    fun onAction(action: LibraryAction) {
        when (action) {
            LibraryAction.ClearFilters -> mutableFilters.update {
                it.copy(
                    query = "",
                    statusFilter = LibraryStatusFilter.ALL,
                    selectedCollectionId = null,
                    selectedTagIds = emptySet(),
                )
            }
            is LibraryAction.SetLayout -> viewModelScope.launch { preferences.setLibraryLayout(action.layout) }
            is LibraryAction.SetQuery -> mutableFilters.update { it.copy(query = action.query) }
            is LibraryAction.SetStatusFilter -> mutableFilters.update { it.copy(statusFilter = action.filter) }
            is LibraryAction.SetCollection -> mutableFilters.update { it.copy(selectedCollectionId = action.id) }
            is LibraryAction.SetTagFilter -> mutableFilters.update { it.copy(selectedTagIds = action.ids) }
            is LibraryAction.SetSortOrder -> mutableFilters.update { it.copy(sortOrder = action.sortOrder) }
        }
    }

    private fun availableTagIds(papers: List<PaperUi>): Set<Long> {
        if (papers !== tagIdsSource) {
            tagIds = papers.asSequence().flatMap { it.tags.asSequence() }.mapTo(hashSetOf()) { it.id }
            tagIdsSource = papers
        }
        return tagIds
    }

    suspend fun downloadedPaper(manifestationId: String): DownloadedPaper? =
        logic.downloads.downloadedPaper(ManifestationId(manifestationId))
}
