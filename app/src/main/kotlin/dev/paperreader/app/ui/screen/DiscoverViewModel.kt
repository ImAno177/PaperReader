package dev.paperreader.app.ui.screen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.paperreader.app.settings.PaperReaderPreferences
import dev.paperreader.app.ui.PaperReaderSearchController
import dev.paperreader.app.ui.SavedSearchActionController
import dev.paperreader.app.ui.SavedSearchActionUiState
import dev.paperreader.app.ui.SearchUiState
import dev.paperreader.app.ui.model.PaperUi
import dev.paperreader.app.ui.model.SearchPaperUi
import dev.paperreader.app.ui.model.toPaperUi
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.state.asLoadState
import dev.paperreader.logic.PaperReaderLogic
import dev.paperreader.logic.domain.SavedSearchFeed
import kotlinx.coroutines.flow.StateFlow

sealed interface DiscoverAction {
    data class Search(val query: String) : DiscoverAction
    data object ClearSearch : DiscoverAction
    data class Save(val result: SearchPaperUi) : DiscoverAction
    data class CreateSavedSearch(val query: String) : DiscoverAction
}

class DiscoverViewModel(
    private val logic: PaperReaderLogic,
    private val preferences: PaperReaderPreferences,
) : ViewModel() {
    private val library: StateFlow<LoadState<List<PaperUi>>> = logic.useCases.observeLibrary
        .subscribe()
        .asLoadState(viewModelScope) { papers -> papers.map { it.toPaperUi() } }
    private val searchController = PaperReaderSearchController(
        logic = logic,
        scope = viewModelScope,
        providers = logic.providers.state,
        preferences = preferences,
        library = library,
    )
    private val savedSearchController = SavedSearchActionController(
        logic = logic,
        scope = viewModelScope,
        providers = logic.providers.state,
    )

    val uiState: StateFlow<SearchUiState> = searchController.search
    val savedSearches: StateFlow<LoadState<List<SavedSearchFeed>>> = savedSearchController.savedSearches
    val savedSearchActions: StateFlow<SavedSearchActionUiState> = savedSearchController.savedSearchActions

    fun onAction(action: DiscoverAction) {
        when (action) {
            is DiscoverAction.Search -> searchController.search(action.query)
            DiscoverAction.ClearSearch -> searchController.clearSearch()
            is DiscoverAction.Save -> searchController.save(action.result)
            is DiscoverAction.CreateSavedSearch -> {
                val searchState = searchController.search.value
                savedSearchController.createSavedSearch(
                    query = action.query,
                    submittedQuery = searchState.submittedQuery,
                    submittedProviderIds = searchState.providerIds,
                )
            }
        }
    }
}
