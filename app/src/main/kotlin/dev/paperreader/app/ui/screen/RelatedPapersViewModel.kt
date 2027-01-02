package dev.paperreader.app.ui.screen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.paperreader.app.ui.ProviderFailureKind
import dev.paperreader.app.ui.model.SavedPaperIndex
import dev.paperreader.app.ui.model.SearchPaperUi
import dev.paperreader.app.ui.model.toSearchPaperUi
import dev.paperreader.logic.PaperReaderLogic
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.provider.PaperRelation
import dev.paperreader.logic.provider.ProviderException
import dev.paperreader.logic.usecase.RelatedPapersPageKey
import dev.paperreader.logic.usecase.RelatedPapersResult
import dev.paperreader.logic.usecase.SearchResultCluster
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class RelatedPapersProblem { NOT_SAVED, NO_PROVIDER, NO_IDENTIFIER }

data class RelatedPapersUiState(
    val relation: PaperRelation,
    val loading: Boolean = true,
    val results: List<SearchPaperUi> = emptyList(),
    val problem: RelatedPapersProblem? = null,
    val failure: ProviderFailureKind? = null,
    val providerName: String? = null,
    val canLoadMore: Boolean = false,
    val loadingMore: Boolean = false,
    val savingKeys: Set<String> = emptySet(),
    val savedWorkIds: Map<String, String> = emptyMap(),
    val saveFailedKeys: Set<String> = emptySet(),
)

sealed interface RelatedPapersAction {
    data object Retry : RelatedPapersAction
    data object LoadMore : RelatedPapersAction
    data class Save(val result: SearchPaperUi) : RelatedPapersAction
}

class RelatedPapersViewModel(
    private val logic: PaperReaderLogic,
    private val workId: String,
    relation: PaperRelation,
) : ViewModel() {
    private val mutable = MutableStateFlow(RelatedPapersUiState(relation))
    private val newlySaved = MutableStateFlow<Map<String, String>>(emptyMap())
    private var previousWorkIds: Set<String> = emptySet()
    private var next: RelatedPapersPageKey? = null
    private var job: Job? = null

    private val library = logic.useCases.observeLibrary
        .subscribeIdentifiers()
        .map(::SavedPaperIndex)
        .flowOn(Dispatchers.Default)
        .onEach { index ->
            newlySaved.value = newlySaved.value.filterValues { id ->
                id !in previousWorkIds || id in index.workIds
            }
            previousWorkIds = index.workIds
        }

    val uiState: StateFlow<RelatedPapersUiState> = combine(mutable, library, newlySaved) { state, index, saved ->
        state.copy(savedWorkIds = index.savedWorkIdsFor(state.results, saved))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), mutable.value)

    init {
        loadFirstPage()
    }

    fun onAction(action: RelatedPapersAction) {
        when (action) {
            RelatedPapersAction.Retry -> loadFirstPage()
            RelatedPapersAction.LoadMore -> loadMore()
            is RelatedPapersAction.Save -> save(action.result)
        }
    }

    private fun loadFirstPage() {
        job?.cancel()
        next = null
        mutable.value = RelatedPapersUiState(mutable.value.relation)
        job = viewModelScope.launch {
            val result = logic.useCases.loadRelatedPapers.await(WorkId(workId), mutable.value.relation)
            apply(result, append = false)
        }
    }

    private fun loadMore() {
        val key = next ?: return
        if (mutable.value.loadingMore || job?.isActive == true) return
        mutable.value = mutable.value.copy(loadingMore = true, failure = null)
        job = viewModelScope.launch { apply(logic.useCases.loadRelatedPapers.await(key), append = true) }
    }

    private fun apply(result: RelatedPapersResult, append: Boolean) {
        val current = mutable.value
        mutable.value = when (result) {
            is RelatedPapersResult.Loaded -> {
                next = result.next
                val providerNames = providerNames()
                val page = result.papers.map { SearchResultCluster(listOf(it)).toSearchPaperUi(providerNames) }
                val merged = if (append) current.results + page else page
                current.copy(
                    loading = false,
                    loadingMore = false,
                    results = merged.distinctBy(SearchPaperUi::key),
                    providerName = providerNames[result.providerId] ?: result.providerId,
                    canLoadMore = result.next != null,
                    failure = null,
                )
            }
            is RelatedPapersResult.Failed -> current.copy(
                loading = false,
                loadingMore = false,
                failure = result.error.toFailureKind(),
                providerName = providerNames()[result.providerId] ?: result.providerId,
            )
            RelatedPapersResult.PaperNotFound -> current.copy(loading = false, problem = RelatedPapersProblem.NOT_SAVED)
            RelatedPapersResult.NoProvider -> current.copy(loading = false, problem = RelatedPapersProblem.NO_PROVIDER)
            RelatedPapersResult.NoIdentifier -> current.copy(loading = false, problem = RelatedPapersProblem.NO_IDENTIFIER)
        }
    }

    private fun save(result: SearchPaperUi) {
        val current = uiState.value
        if (result.key in current.savingKeys || result.key in current.savedWorkIds) return
        mutable.value = mutable.value.copy(
            savingKeys = mutable.value.savingKeys + result.key,
            saveFailedKeys = mutable.value.saveFailedKeys - result.key,
        )
        viewModelScope.launch {
            try {
                val saved = logic.useCases.saveSearchResult.await(SearchResultCluster(result.records))
                newlySaved.value = newlySaved.value + (result.key to saved.value)
                mutable.value = mutable.value.copy(savingKeys = mutable.value.savingKeys - result.key)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutable.value = mutable.value.copy(
                    savingKeys = mutable.value.savingKeys - result.key,
                    saveFailedKeys = mutable.value.saveFailedKeys + result.key,
                )
            }
        }
    }

    private fun providerNames(): Map<String, String> =
        logic.providers.state.value.installed.associate { it.descriptor.id to it.descriptor.displayName }
}

private fun ProviderException.toFailureKind(): ProviderFailureKind = when (this) {
    is ProviderException.RateLimited -> ProviderFailureKind.RATE_LIMITED
    is ProviderException.InvalidResponse -> ProviderFailureKind.INVALID_RESPONSE
    is ProviderException.Unavailable -> ProviderFailureKind.UNAVAILABLE
}
