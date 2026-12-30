package dev.paperreader.app.ui.screen

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.paperreader.app.download.DownloadWorkScheduler
import dev.paperreader.app.library.PaperRemovalQueue
import dev.paperreader.app.ui.model.PaperCollectionUi
import dev.paperreader.app.ui.model.PaperUi
import dev.paperreader.app.ui.model.TagSummaryUi
import dev.paperreader.app.ui.model.toPaperCollectionUi
import dev.paperreader.app.ui.model.toPaperUi
import dev.paperreader.app.ui.model.toTagSummaryUi
import dev.paperreader.app.ui.state.DownloadActionUiState
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.state.toLoadStateFlow
import dev.paperreader.logic.PaperReaderLogic
import dev.paperreader.logic.domain.CollectionId
import dev.paperreader.logic.domain.ManifestationId
import dev.paperreader.logic.domain.ReadingStatus
import dev.paperreader.logic.domain.TagId
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.domain.repository.AddPaperTagResult
import dev.paperreader.logic.domain.repository.AddToReadLaterResult
import dev.paperreader.logic.domain.repository.RemoveFromReadLaterResult
import dev.paperreader.logic.domain.repository.RemovePaperResult
import dev.paperreader.logic.domain.repository.RemovePaperTagResult
import dev.paperreader.logic.domain.repository.SetPaperCollectionsResult
import dev.paperreader.logic.domain.repository.SetPaperNoteResult
import dev.paperreader.logic.provider.ProviderCapability
import dev.paperreader.logic.reader.ReadablePaperCacheReadiness
import dev.paperreader.logic.reader.ReadablePaperDocument
import dev.paperreader.logic.reader.ReadablePaperResult
import dev.paperreader.logic.task.DeleteDownloadResult
import dev.paperreader.logic.task.DownloadRequestResult
import dev.paperreader.logic.task.DownloadedPaper
import dev.paperreader.logic.task.PaperTask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.CancellationException

@Immutable
data class PaperDetailUiState(
    val paper: LoadState<PaperUi?> = LoadState.Loading,
    val collections: LoadState<List<PaperCollectionUi>> = LoadState.Loading,
    val tags: LoadState<List<TagSummaryUi>> = LoadState.Loading,
    val tasks: LoadState<List<PaperTask>> = LoadState.Loading,
    val downloadActions: DownloadActionUiState = DownloadActionUiState(),
    val readableCacheReadiness: Map<String, ReadablePaperCacheReadiness> = emptyMap(),
)

sealed interface PaperDetailAction {
    data class SetStatus(val status: ReadingStatus) : PaperDetailAction
    data object RepairSavedPaper : PaperDetailAction
    data class RequestDownload(val manifestationId: String) : PaperDetailAction
    data object FindOpenAccessPdf : PaperDetailAction
}

class PaperDetailViewModel(
    private val logic: PaperReaderLogic,
    private val downloadWorkScheduler: DownloadWorkScheduler,
    private val paperRemovals: PaperRemovalQueue,
    private val workId: String,
) : ViewModel() {
    private val mutableDownloadActions = MutableStateFlow(DownloadActionUiState())
    private val mutableReadiness = MutableStateFlow<Map<String, ReadablePaperCacheReadiness>>(emptyMap())
    private val repairing = mutableSetOf<String>()
    private var latestLoadedPaper: PaperUi? = null
    private var readinessIdentity: List<Triple<String, String, String?>>? = null
    private var readinessJob: Job? = null
    private val openAccessLookup = OpenAccessPdfLookupController(viewModelScope) {
        logic.useCases.openAccessPdf.await(WorkId(workId))
    }
    val openAccessPdf: StateFlow<OpenAccessPdfSection> = combine(
        openAccessLookup.state,
        logic.providers.state,
    ) { lookup, providers ->
        OpenAccessPdfSection(state = lookup, lookupTypes = providerLookupTypes(providers))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), OpenAccessPdfSection())

    val uiState: StateFlow<PaperDetailUiState> = combine(
        logic.useCases.observeLibrary
            .subscribe(WorkId(workId))
            .toLoadStateFlow { it?.toPaperUi() }
            .onEach(::handlePaperUpdate),
        combine(
            logic.useCases.observeCollections
                .subscribe()
                .toLoadStateFlow { collections -> collections.map { it.toPaperCollectionUi() } },
            logic.useCases.observeTags
                .subscribe()
                .toLoadStateFlow { tags -> tags.map { it.toTagSummaryUi() } },
        ) { collections, tags -> collections to tags },
        logic.tasks.tasksForWork(WorkId(workId)).toLoadStateFlow { it },
        mutableDownloadActions,
        mutableReadiness,
    ) { paper, (collections, tags), tasks, downloadActions, readiness ->
        PaperDetailUiState(
            paper = paper,
            collections = collections,
            tags = tags,
            tasks = tasks,
            downloadActions = downloadActions,
            readableCacheReadiness = readiness,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
        initialValue = PaperDetailUiState(),
    )

    val citationGraphAvailable: StateFlow<Boolean> = logic.providers.state
        .map { state ->
            state.installed.any {
                it.descriptor.id !in state.disabledProviderIds &&
                    ProviderCapability.CITATION_GRAPH in it.descriptor.capabilities
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun onAction(action: PaperDetailAction) {
        when (action) {
            is PaperDetailAction.SetStatus -> setReadingStatus(action.status)
            PaperDetailAction.RepairSavedPaper -> repairSavedPaper()
            is PaperDetailAction.RequestDownload -> requestDownload(action.manifestationId)
            PaperDetailAction.FindOpenAccessPdf -> openAccessLookup.start()
        }
    }

    private fun handlePaperUpdate(paper: LoadState<PaperUi?>) {
        val loadedPaper = (paper as? LoadState.Ready)?.value
        latestLoadedPaper = loadedPaper
        if (loadedPaper == null) {
            readinessIdentity = null
            readinessJob?.cancel()
            mutableReadiness.value = emptyMap()
        } else {
            refreshReadablePaperCacheReadiness(loadedPaper)
        }
    }

    private fun setReadingStatus(status: ReadingStatus) {
        viewModelScope.launch { logic.useCases.setReadingStatus.await(WorkId(workId), status) }
    }

    private fun repairSavedPaper() {
        if (!repairing.add(workId)) return
        viewModelScope.launch {
            try {
                logic.useCases.repairSavedPaper.await(WorkId(workId))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
            } finally {
                repairing.remove(workId)
            }
        }
    }

    private fun requestDownload(manifestationId: String) {
        val started = mutableDownloadActions.value.let { current ->
            if (manifestationId in current.requestingManifestations) {
                false
            } else {
                mutableDownloadActions.update { latest ->
                    latest.copy(
                        requestingManifestations = latest.requestingManifestations + manifestationId,
                        failedManifestations = latest.failedManifestations - manifestationId,
                    )
                }
                true
            }
        }
        if (!started) return
        viewModelScope.launch {
            try {
                when (val result = logic.downloads.requestDownload(WorkId(workId), ManifestationId(manifestationId))) {
                    is DownloadRequestResult.Enqueued -> downloadWorkScheduler.enqueue(result.task.id)
                    is DownloadRequestResult.AlreadyDownloaded -> Unit
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableDownloadActions.update {
                    it.copy(failedManifestations = it.failedManifestations + manifestationId)
                }
            } finally {
                mutableDownloadActions.update {
                    it.copy(requestingManifestations = it.requestingManifestations - manifestationId)
                }
            }
        }
    }

    suspend fun remove(): RemovePaperResult {
        val outcome = paperRemovals.schedule(listOf(workId))
        return if (outcome.scheduled > 0) RemovePaperResult.Removed else outcome.reason
    }

    suspend fun setCollections(collectionIds: Set<Long>): SetPaperCollectionsResult =
        logic.useCases.setPaperCollections.await(WorkId(workId), collectionIds.map(::CollectionId).toSet())

    suspend fun addTag(name: String): AddPaperTagResult = logic.useCases.addPaperTag.await(WorkId(workId), name)

    suspend fun removeTag(id: Long): RemovePaperTagResult =
        logic.useCases.removePaperTag.await(WorkId(workId), TagId(id))

    suspend fun setPaperNote(text: String): SetPaperNoteResult =
        logic.useCases.setPaperNote.await(WorkId(workId), text)

    suspend fun addToReadLater(): AddToReadLaterResult = logic.useCases.addToReadLater.await(WorkId(workId))

    suspend fun removeFromReadLater(): RemoveFromReadLaterResult =
        logic.useCases.removeFromReadLater.await(WorkId(workId))

    suspend fun recordedPaper(manifestationId: String): DownloadedPaper? =
        logic.downloads.recordedPaper(ManifestationId(manifestationId))

    suspend fun loadReadablePaper(
        manifestationId: String,
        retainDocumentSha256: String?,
    ): ReadablePaperResult {
        readinessJob?.cancel()
        val result = logic.useCases.loadReadablePaper.await(
            WorkId(workId),
            ManifestationId(manifestationId),
            retainDocumentSha256,
        )
        refreshReadablePaperCacheReadiness()
        return result
    }

    fun refreshReadablePaperCacheReadiness() {
        val paper = latestLoadedPaper ?: (uiState.value.paper as? LoadState.Ready)?.value ?: return
        readinessIdentity = null
        refreshReadablePaperCacheReadiness(paper)
    }

    suspend fun readReadablePaperAsset(document: ReadablePaperDocument, assetId: String): ByteArray? =
        withContext(Dispatchers.IO) {
            logic.readReadablePaperAsset(document, assetId)
        }

    suspend fun deleteDownload(manifestationId: String): DeleteDownloadResult =
        logic.downloads.deleteDownload(WorkId(workId), ManifestationId(manifestationId))

    private fun refreshReadablePaperCacheReadiness(paper: PaperUi) {
        val identity = paper.manifestations.map { Triple(it.id, it.source, it.version) }
        if (identity == readinessIdentity) return
        readinessIdentity = identity
        readinessJob?.cancel()
        readinessJob = viewModelScope.launch {
            val byId = try {
                logic.useCases.readablePaperCacheReadiness.awaitAll(WorkId(workId))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyMap()
            }
            val readiness = paper.manifestations.associate { manifestation ->
                manifestation.id to (byId[ManifestationId(manifestation.id)] ?: ReadablePaperCacheReadiness.NOT_CACHED)
            }
            mutableReadiness.value = readiness
        }
    }
}
