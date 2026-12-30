package dev.paperreader.app.ui.screen

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.paperreader.app.continuereading.continueReadingPaper
import dev.paperreader.app.settings.PaperReaderPreferences
import dev.paperreader.app.ui.model.LibraryLayout
import dev.paperreader.app.ui.model.LibraryResultsCache
import dev.paperreader.app.ui.model.LibrarySortOrder
import dev.paperreader.app.ui.model.LibraryStatusFilter
import dev.paperreader.app.ui.model.PaperUi
import dev.paperreader.app.ui.model.asLibraryState
import dev.paperreader.app.ui.model.tagIds
import dev.paperreader.app.ui.model.toPaperCollectionUi
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.state.toLoadStateFlow
import dev.paperreader.logic.PaperReaderLogic
import dev.paperreader.logic.domain.CollectionId
import dev.paperreader.logic.domain.ManifestationId
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.domain.repository.SetPaperCollectionsResult
import dev.paperreader.logic.task.DownloadedPaper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    private val collectionAddFailed = MutableStateFlow(false)
    val resultsCache = LibraryResultsCache()
    val uiState: StateFlow<LibraryUiState> = combine(
        logic.useCases.observeLibrary.subscribe()
            .asLibraryState(logic.useCases.observeLibraryHighlightText.subscribe(), viewModelScope)
            .map { papers -> papers to (papers as? LoadState.Ready)?.value?.tagIds() },
        logic.useCases.observeCollections.subscribe().toLoadStateFlow { collections ->
            collections.map { it.toPaperCollectionUi() }
        },
        preferences.libraryLayout,
        mutableFilters,
        collectionAddFailed,
    ) { (papers, availableTagIds), collections, layout, filters, addFailed ->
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
            collectionAddFailed = addFailed,
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
        initialValue = LibraryUiState(),
    )

    var query by mutableStateOf("")
        private set

    fun onAction(action: LibraryAction) {
        when (action) {
            LibraryAction.ClearFilters -> {
                query = ""
                mutableFilters.update {
                    it.copy(
                        query = "",
                        statusFilter = LibraryStatusFilter.ALL,
                        selectedCollectionId = null,
                        selectedTagIds = emptySet(),
                    )
                }
            }
            is LibraryAction.SetLayout -> viewModelScope.launch { preferences.setLibraryLayout(action.layout) }
            is LibraryAction.SetQuery -> {
                query = action.query
                mutableFilters.update { it.copy(query = action.query) }
            }
            is LibraryAction.SetStatusFilter -> mutableFilters.update { it.copy(statusFilter = action.filter) }
            is LibraryAction.SetCollection -> mutableFilters.update { it.copy(selectedCollectionId = action.id) }
            is LibraryAction.SetTagFilter -> mutableFilters.update { it.copy(selectedTagIds = action.ids) }
            is LibraryAction.SetSortOrder -> mutableFilters.update { it.copy(sortOrder = action.sortOrder) }
            is LibraryAction.AddToCollection -> viewModelScope.launch {
                val failed = action.papers.filter { action.collectionId !in it.collectionIds }.count { paper ->
                    try {
                        logic.useCases.setPaperCollections.await(
                            WorkId(paper.id),
                            (paper.collectionIds + action.collectionId).map(::CollectionId).toSet(),
                        ) != SetPaperCollectionsResult.Updated
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        true
                    }
                }
                if (failed > 0) collectionAddFailed.value = true
            }
            LibraryAction.DismissCollectionAddFailure -> collectionAddFailed.value = false
        }
    }

    suspend fun recordedPaper(manifestationId: String): DownloadedPaper? =
        logic.downloads.recordedPaper(ManifestationId(manifestationId))

    suspend fun continueReadingPaper(): PaperUi? = withContext(Dispatchers.IO) {
        logic.useCases.observeLibrary.subscribe().first().continueReadingPaper()
    }
}
