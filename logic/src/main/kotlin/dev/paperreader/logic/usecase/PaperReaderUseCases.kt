package dev.paperreader.logic.usecase

import dev.paperreader.logic.domain.Annotation
import dev.paperreader.logic.domain.AnnotationSelection
import dev.paperreader.logic.domain.LibraryAnnotation
import dev.paperreader.logic.domain.LibraryHighlightText
import dev.paperreader.logic.domain.PaperManifestation
import dev.paperreader.logic.domain.PaperTag
import dev.paperreader.logic.domain.TagId
import dev.paperreader.logic.domain.TagSummary
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.domain.repository.AddPaperTagResult
import dev.paperreader.logic.domain.repository.DeleteTagResult
import dev.paperreader.logic.domain.repository.RemovePaperTagResult
import dev.paperreader.logic.domain.repository.RenameTagResult
import dev.paperreader.logic.domain.repository.TagRepository
import dev.paperreader.logic.domain.repository.PaperNoteRepository
import dev.paperreader.logic.domain.repository.ReadLaterRepository
import dev.paperreader.logic.domain.repository.SetPaperNoteResult
import dev.paperreader.logic.domain.repository.AddToReadLaterResult
import dev.paperreader.logic.domain.repository.MoveReadLaterResult
import dev.paperreader.logic.domain.repository.ReadLaterDirection
import dev.paperreader.logic.domain.repository.RemoveFromReadLaterResult
import dev.paperreader.logic.domain.LibraryStats
import dev.paperreader.logic.domain.repository.LibraryRepository
import dev.paperreader.logic.domain.repository.LibraryStatsRepository
import dev.paperreader.logic.domain.repository.AnnotationRepository
import dev.paperreader.logic.domain.repository.RemoveAnnotationResult
import dev.paperreader.logic.domain.repository.RestoreAnnotationResult
import dev.paperreader.logic.domain.repository.SaveAnnotationResult
import dev.paperreader.logic.domain.repository.UpdateAnnotationNoteResult
import dev.paperreader.logic.domain.repository.LocalPdfImportRepository
import dev.paperreader.logic.domain.repository.MetadataBackupRepository
import dev.paperreader.logic.backup.MetadataBackupExportResult
import dev.paperreader.logic.backup.MetadataRestorePreviewResult
import dev.paperreader.logic.backup.MetadataRestoreResult
import dev.paperreader.logic.domain.LocalPdfCandidate
import dev.paperreader.logic.domain.LocalPdfImportResult
import dev.paperreader.logic.domain.PrepareLocalPdfResult
import dev.paperreader.logic.domain.repository.ReadingBookmarkRepository
import dev.paperreader.logic.domain.repository.SavedSearchRepository
import dev.paperreader.logic.domain.history.ReadingHistoryRepository
import dev.paperreader.logic.provider.RemotePaper
import dev.paperreader.logic.reader.ReadablePaperFailure
import dev.paperreader.logic.reader.ReadablePaperLoader
import dev.paperreader.logic.reader.ReadablePaperResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.time.Instant

data class PaperReaderUseCases(
    val observeLibrary: ObserveLibrary,
    val observeCollections: ObserveCollections,
    val observeLibraryStats: ObserveLibraryStats,
    val savePaper: SavePaper,
    val saveSearchResult: SaveSearchResult,
    val getPaper: GetPaper,
    val repairSavedPaper: RepairSavedPaper,
    val openAccessPdf: FindOpenAccessPdf,
    val removePaper: RemovePaper,
    val createCollection: CreateCollection,
    val renameCollection: RenameCollection,
    val deleteCollection: DeleteCollection,
    val addPaperToCollection: AddPaperToCollection,
    val setPaperCollections: SetPaperCollections,
    val observeTags: ObserveTags,
    val addPaperTag: AddPaperTag,
    val removePaperTag: RemovePaperTag,
    val renameTag: RenameTag,
    val deleteTag: DeleteTag,
    val setPaperNote: SetPaperNote,
    val addToReadLater: AddToReadLater,
    val removeFromReadLater: RemoveFromReadLater,
    val moveReadLater: MoveReadLater,
    val updateReadingState: UpdateReadingState,
    val observeReadingBookmarks: ObserveReadingBookmarks,
    val toggleReadingBookmark: ToggleReadingBookmark,
    val removeReadingBookmark: RemoveReadingBookmark,
    val observeAnnotations: ObserveAnnotations,
    val observeLibraryAnnotations: ObserveLibraryAnnotations,
    val observeLibraryHighlightText: ObserveLibraryHighlightText,
    val saveAnnotation: SaveAnnotation,
    val updateAnnotationNote: UpdateAnnotationNote,
    val removeAnnotation: RemoveAnnotation,
    val restoreAnnotation: RestoreAnnotation,
    val setReadingStatus: SetReadingStatus,
    val searchPapers: SearchPapers,
    val loadRelatedPapers: LoadRelatedPapers,
    val observeReadingHistory: ObserveReadingHistory,
    val observeReadingDays: ObserveReadingDays,
    val recordReadingSession: RecordReadingSession,
    val removeReadingHistory: RemoveReadingHistory,
    val loadReadablePaper: LoadReadablePaper,
    val readablePaperCacheReadiness: GetReadablePaperCacheReadiness,
    val prepareLocalPdf: PrepareLocalPdf,
    val recoverPendingLocalPdf: RecoverPendingLocalPdf,
    val importLocalPdf: ImportLocalPdf,
    val discardPendingLocalPdf: DiscardPendingLocalPdf,
    val createMetadataBackup: CreateMetadataBackup,
    val previewMetadataRestore: PreviewMetadataRestore,
    val restoreMetadataBackup: RestoreMetadataBackup,
    val observeSavedSearches: ObserveSavedSearches,
    val createSavedSearch: CreateSavedSearch,
    val deleteSavedSearch: DeleteSavedSearch,
    val refreshSavedSearch: RefreshSavedSearch,
    val refreshAllSavedSearches: RefreshAllSavedSearches,
    val markSavedSearchHitRead: MarkSavedSearchHitRead,
    val saveSavedSearchHit: SaveSavedSearchHit,
    val exportBibliography: ExportBibliography,
    val previewBibliographyImport: PreviewBibliographyImport,
    val importBibliography: ImportBibliography,
    val exportNotesMarkdown: ExportNotesMarkdown,
)

internal fun paperReaderUseCases(
    repository: LibraryRepository,
    historyRepository: ReadingHistoryRepository,
    bookmarkRepository: ReadingBookmarkRepository,
    search: FederatedPaperSearch,
    localPdfImportRepository: LocalPdfImportRepository = UnavailableLocalPdfImportRepository,
    metadataBackupRepository: MetadataBackupRepository = UnavailableMetadataBackupRepository,
    savedSearchRepository: SavedSearchRepository = UnavailableSavedSearchRepository,
    providerManager: dev.paperreader.logic.provider.ProviderManager =
        dev.paperreader.logic.provider.MutableProviderManager(emptyList()),
    readablePaperLoader: ReadablePaperLoader = ReadablePaperLoader { _, _, _ ->
        ReadablePaperResult.Unavailable(ReadablePaperFailure.OFFLINE_OR_UNAVAILABLE)
    },
    annotationRepository: AnnotationRepository = UnavailableAnnotationRepository,
    removeReadableArtifacts: suspend (PaperManifestation) -> Unit = {},
    annotationSnapshot: suspend () -> List<dev.paperreader.logic.interop.AnnotatedPaperSnapshot> = { emptyList() },
    libraryStatsRepository: LibraryStatsRepository = UnavailableLibraryStatsRepository,
    tagRepository: TagRepository = UnavailableTagRepository,
    paperNoteRepository: PaperNoteRepository = UnavailablePaperNoteRepository,
    readLaterRepository: ReadLaterRepository = UnavailableReadLaterRepository,
) : PaperReaderUseCases {
    val refreshSavedSearch = RefreshSavedSearch(savedSearchRepository, providerManager)
    val savedPaperEnricher = ReadableManifestationResolver(providerManager)
    val repairSavedPaper = RepairSavedPaper(repository, source = savedPaperEnricher)
    return PaperReaderUseCases(
    observeLibrary = ObserveLibrary(repository),
    observeCollections = ObserveCollections(repository),
    observeLibraryStats = ObserveLibraryStats(libraryStatsRepository),
    savePaper = SavePaper(repository, savedPaperEnricher),
    saveSearchResult = SaveSearchResult(repository, savedPaperEnricher),
    getPaper = GetPaper(repository),
    repairSavedPaper = repairSavedPaper,
    openAccessPdf = FindOpenAccessPdf(repository, savedPaperEnricher),
    removePaper = RemovePaper(
        repository = repository,
        removeReadableArtifacts = removeReadableArtifacts,
        exclusiveRemoval = { workId, remove -> repairSavedPaper.exclusively(workId, remove) },
    ),
    createCollection = CreateCollection(repository),
    renameCollection = RenameCollection(repository),
    deleteCollection = DeleteCollection(repository),
    addPaperToCollection = AddPaperToCollection(repository),
    setPaperCollections = SetPaperCollections(repository),
    observeTags = ObserveTags(tagRepository),
    addPaperTag = AddPaperTag(tagRepository),
    removePaperTag = RemovePaperTag(tagRepository),
    renameTag = RenameTag(tagRepository),
    deleteTag = DeleteTag(tagRepository),
    setPaperNote = SetPaperNote(paperNoteRepository),
    addToReadLater = AddToReadLater(readLaterRepository),
    removeFromReadLater = RemoveFromReadLater(readLaterRepository),
    moveReadLater = MoveReadLater(readLaterRepository),
    updateReadingState = UpdateReadingState(repository),
    observeReadingBookmarks = ObserveReadingBookmarks(bookmarkRepository),
    toggleReadingBookmark = ToggleReadingBookmark(bookmarkRepository),
    removeReadingBookmark = RemoveReadingBookmark(bookmarkRepository),
    observeAnnotations = ObserveAnnotations(annotationRepository),
    observeLibraryAnnotations = ObserveLibraryAnnotations(annotationRepository),
    observeLibraryHighlightText = ObserveLibraryHighlightText(annotationRepository),
    saveAnnotation = SaveAnnotation(annotationRepository),
    updateAnnotationNote = UpdateAnnotationNote(annotationRepository),
    removeAnnotation = RemoveAnnotation(annotationRepository),
    restoreAnnotation = RestoreAnnotation(annotationRepository),
    setReadingStatus = SetReadingStatus(repository),
    searchPapers = SearchPapers(search),
    loadRelatedPapers = LoadRelatedPapers(repository, providerManager),
    observeReadingHistory = ObserveReadingHistory(historyRepository),
    observeReadingDays = ObserveReadingDays(historyRepository),
    recordReadingSession = RecordReadingSession(historyRepository),
    removeReadingHistory = RemoveReadingHistory(historyRepository),
    loadReadablePaper = LoadReadablePaper(repository, readablePaperLoader),
    readablePaperCacheReadiness = GetReadablePaperCacheReadiness(repository, readablePaperLoader),
    prepareLocalPdf = PrepareLocalPdf(localPdfImportRepository),
    recoverPendingLocalPdf = RecoverPendingLocalPdf(localPdfImportRepository),
    importLocalPdf = ImportLocalPdf(localPdfImportRepository),
    discardPendingLocalPdf = DiscardPendingLocalPdf(localPdfImportRepository),
    createMetadataBackup = CreateMetadataBackup(metadataBackupRepository),
    previewMetadataRestore = PreviewMetadataRestore(metadataBackupRepository),
    restoreMetadataBackup = RestoreMetadataBackup(metadataBackupRepository),
    observeSavedSearches = ObserveSavedSearches(savedSearchRepository),
    createSavedSearch = CreateSavedSearch(savedSearchRepository),
    deleteSavedSearch = DeleteSavedSearch(savedSearchRepository),
    refreshSavedSearch = refreshSavedSearch,
    refreshAllSavedSearches = RefreshAllSavedSearches(savedSearchRepository, refreshSavedSearch),
    markSavedSearchHitRead = MarkSavedSearchHitRead(savedSearchRepository),
    saveSavedSearchHit = SaveSavedSearchHit(savedSearchRepository, repository, savedPaperEnricher),
    exportBibliography = ExportBibliography(repository),
    previewBibliographyImport = PreviewBibliographyImport(repository),
    importBibliography = ImportBibliography(repository),
    exportNotesMarkdown = ExportNotesMarkdown(annotationSnapshot),
)
}

private object UnavailableAnnotationRepository : AnnotationRepository {
    override fun observe(workId: WorkId, documentSha256: String): Flow<List<Annotation>> =
        kotlinx.coroutines.flow.flowOf(emptyList())

    override fun observeLibrary(): Flow<List<LibraryAnnotation>> =
        kotlinx.coroutines.flow.flowOf(emptyList())

    override fun observeLibraryHighlightText(): Flow<List<LibraryHighlightText>> =
        kotlinx.coroutines.flow.flowOf(emptyList())

    override suspend fun save(
        workId: WorkId,
        selection: AnnotationSelection,
        note: String?,
    ): SaveAnnotationResult = SaveAnnotationResult.DocumentNotCurrent

    override suspend fun updateNote(id: String, note: String?): UpdateAnnotationNoteResult =
        UpdateAnnotationNoteResult.NotFound

    override suspend fun remove(id: String): RemoveAnnotationResult = RemoveAnnotationResult.NotFound

    override suspend fun restore(annotation: Annotation): RestoreAnnotationResult = RestoreAnnotationResult.PaperNotFound
}

private object UnavailableTagRepository : TagRepository {
    override val summaries: Flow<List<TagSummary>> = kotlinx.coroutines.flow.flowOf(emptyList())

    override fun observePaperTags(workId: WorkId): Flow<List<PaperTag>> = kotlinx.coroutines.flow.flowOf(emptyList())

    override suspend fun addToPaper(workId: WorkId, name: String): AddPaperTagResult = AddPaperTagResult.PaperNotFound

    override suspend fun removeFromPaper(workId: WorkId, tagId: TagId): RemovePaperTagResult =
        RemovePaperTagResult.NotFound

    override suspend fun rename(id: TagId, name: String): RenameTagResult = RenameTagResult.NotFound

    override suspend fun delete(id: TagId): DeleteTagResult = DeleteTagResult.NotFound
}

private object UnavailableLibraryStatsRepository : LibraryStatsRepository {
    override fun observeStats(): Flow<LibraryStats> = flow { error("Library statistics are not configured") }
}

private object UnavailableLocalPdfImportRepository : LocalPdfImportRepository {
    override suspend fun prepare(sourceUri: String): PrepareLocalPdfResult =
        PrepareLocalPdfResult.Rejected(dev.paperreader.logic.domain.LocalPdfImportFailure.SOURCE_UNAVAILABLE)

    override suspend fun recoverPending(): LocalPdfCandidate? = null

    override suspend fun import(importToken: String, title: String): LocalPdfImportResult =
        LocalPdfImportResult.Rejected(dev.paperreader.logic.domain.LocalPdfImportFailure.SOURCE_UNAVAILABLE)

    override suspend fun discard(importToken: String) = Unit
}

private object UnavailableMetadataBackupRepository : MetadataBackupRepository {
    private val failure = dev.paperreader.logic.backup.MetadataBackupError.Rejected("unavailable", "Metadata backup is not configured")
    override suspend fun export(): MetadataBackupExportResult = MetadataBackupExportResult.Rejected(failure)
    override suspend fun preview(bytes: ByteArray): MetadataRestorePreviewResult = MetadataRestorePreviewResult.Rejected(failure)
    override suspend fun restore(bytes: ByteArray): MetadataRestoreResult = MetadataRestoreResult.Rejected(failure)
}

private object UnavailableSavedSearchRepository : SavedSearchRepository {
    override val feeds: Flow<List<dev.paperreader.logic.domain.SavedSearchFeed>> =
        kotlinx.coroutines.flow.flowOf(emptyList())

    override suspend fun getRetryDeadlines() = emptyMap<String, java.time.Instant>()
    override suspend fun getSearchIds() = emptyList<dev.paperreader.logic.domain.SavedSearchId>()
    override suspend fun getSearch(id: dev.paperreader.logic.domain.SavedSearchId) = null
    override suspend fun getHit(id: dev.paperreader.logic.domain.SavedSearchHitId) = null
    override suspend fun create(
        queryText: String,
        providerIds: Set<String>,
    ) = dev.paperreader.logic.domain.repository.CreateSavedSearchResult.NoProviders

    override suspend fun delete(id: dev.paperreader.logic.domain.SavedSearchId) =
        dev.paperreader.logic.domain.repository.DeleteSavedSearchResult.NotFound

    override suspend fun recordSuccess(
        id: dev.paperreader.logic.domain.SavedSearchId,
        providerId: String,
        records: List<RemotePaper>,
        checkedAt: Instant,
    ) = 0

    override suspend fun recordFailure(
        id: dev.paperreader.logic.domain.SavedSearchId,
        providerId: String,
        failure: dev.paperreader.logic.domain.SavedSearchFailure,
        checkedAt: Instant,
    ) = Unit

    override suspend fun markHitRead(id: dev.paperreader.logic.domain.SavedSearchHitId) = false
    override suspend fun linkHit(
        id: dev.paperreader.logic.domain.SavedSearchHitId,
        workId: WorkId,
    ) = false
}

private object UnavailablePaperNoteRepository : PaperNoteRepository {
    override suspend fun setNote(workId: WorkId, text: String): SetPaperNoteResult =
        SetPaperNoteResult.PaperNotFound
}

private object UnavailableReadLaterRepository : ReadLaterRepository {
    override suspend fun add(workId: WorkId): AddToReadLaterResult = AddToReadLaterResult.PaperNotFound

    override suspend fun remove(workId: WorkId): RemoveFromReadLaterResult = RemoveFromReadLaterResult.NotQueued

    override suspend fun move(workId: WorkId, direction: ReadLaterDirection): MoveReadLaterResult =
        MoveReadLaterResult.NotQueued
}
