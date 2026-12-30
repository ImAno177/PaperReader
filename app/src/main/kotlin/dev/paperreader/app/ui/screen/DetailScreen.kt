package dev.paperreader.app.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.paperreader.app.R
import dev.paperreader.app.ui.components.PaperAppBarTitle
import dev.paperreader.app.ui.components.PaperIdentityBlock
import dev.paperreader.app.ui.components.PaperPreferenceRow
import dev.paperreader.app.ui.components.PaperProgress
import dev.paperreader.app.ui.components.PaperSectionHeader
import dev.paperreader.app.ui.components.PaperSegmentOption
import dev.paperreader.app.ui.components.PaperSegmentedControl
import dev.paperreader.app.ui.components.PaperStatePanel
import dev.paperreader.app.ui.components.PaperSurface
import dev.paperreader.app.ui.components.PaperTextButton
import dev.paperreader.app.ui.components.paperAuthorSummary
import dev.paperreader.app.ui.components.paperTopRule
import dev.paperreader.app.ui.model.ManifestationUi
import dev.paperreader.app.ui.model.PaperCollectionUi
import dev.paperreader.app.ui.model.PaperUi
import dev.paperreader.app.ui.model.TagSummaryUi
import dev.paperreader.app.ui.model.displayProviderName
import dev.paperreader.app.ui.model.displayValue
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.theme.PaperIcon
import dev.paperreader.app.ui.theme.PaperIconKey
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.app.ui.theme.PaperThemeMode
import dev.paperreader.app.ui.theme.PaperThemePreset
import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.ReadingStatus
import dev.paperreader.logic.domain.isSafeHttpsPdfUrl
import dev.paperreader.logic.domain.repository.AddPaperTagResult
import dev.paperreader.logic.domain.repository.AddToReadLaterResult
import dev.paperreader.logic.domain.repository.RemoveFromReadLaterResult
import dev.paperreader.logic.domain.repository.RemovePaperResult
import dev.paperreader.logic.domain.repository.RemovePaperTagResult
import dev.paperreader.logic.domain.repository.SetPaperCollectionsResult
import dev.paperreader.logic.domain.repository.SetPaperNoteResult
import dev.paperreader.logic.provider.PaperRelation
import dev.paperreader.logic.reader.ReadablePaperDocument
import dev.paperreader.logic.reader.ReadablePaperFailure
import dev.paperreader.logic.reader.ReadablePaperResult
import dev.paperreader.logic.task.DeleteDownloadResult
import dev.paperreader.logic.task.DownloadedPaper
import dev.paperreader.logic.task.PaperTask
import kotlinx.coroutines.launch
import java.util.concurrent.CancellationException

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    state: LoadState<PaperUi?>,
    collections: LoadState<List<PaperCollectionUi>> = LoadState.Loading,
    themePreset: PaperThemePreset = PaperThemePreset.WARM_PAPER,
    themeKey: String = themePreset.storageKey,
    themeMode: PaperThemeMode = PaperThemeMode.SYSTEM,
    showImagesInDescription: Boolean = true,
    downloadTasks: List<PaperTask> = emptyList(),
    requestingManifestations: Set<String> = emptySet(),
    failedManifestations: Set<String> = emptySet(),
    readableCacheReadiness: Map<String, dev.paperreader.logic.reader.ReadablePaperCacheReadiness> = emptyMap(),
    onBack: () -> Unit,
    onStatusChange: (ReadingStatus) -> Unit,
    onRepairSavedPaper: (String) -> Unit = {},
    onRequestDownload: (String) -> Unit = {},
    onGetDownloadedPaper: suspend (String) -> DownloadedPaper? = { null },
    onLoadReadablePaper: suspend (String, String?) -> ReadablePaperResult = { _, _ ->
        ReadablePaperResult.Unavailable(ReadablePaperFailure.OFFLINE_OR_UNAVAILABLE)
    },
    onReadReadableAsset: suspend (ReadablePaperDocument, String) -> ByteArray? = { _, _ -> null },
    onDeleteDownload: suspend (String) -> DeleteDownloadResult = { DeleteDownloadResult.NotFound },
    onRemove: suspend () -> RemovePaperResult,
    onSetCollections: suspend (Set<Long>) -> SetPaperCollectionsResult = {
        SetPaperCollectionsResult.PaperNotFound
    },
    tags: LoadState<List<TagSummaryUi>> = LoadState.Loading,
    onAddTag: suspend (String) -> AddPaperTagResult = { AddPaperTagResult.PaperNotFound },
    onRemoveTag: suspend (Long) -> RemovePaperTagResult = { RemovePaperTagResult.NotFound },
    onSetPaperNote: suspend (String) -> SetPaperNoteResult = { SetPaperNoteResult.PaperNotFound },
    onAddToReadLater: suspend () -> AddToReadLaterResult = { AddToReadLaterResult.PaperNotFound },
    onRemoveFromReadLater: suspend () -> RemoveFromReadLaterResult = { RemoveFromReadLaterResult.NotQueued },
    onRemoved: () -> Unit,
    showCitations: Boolean = false,
    onOpenRelated: (PaperRelation) -> Unit = {},
    openAccessPdf: OpenAccessPdfSection = OpenAccessPdfSection(),
    onFindOpenAccessPdf: () -> Unit = {},
) {
    var showRemovalDialog by rememberSaveable { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    var removalErrorRes by rememberSaveable { mutableStateOf<Int?>(null) }
    var showCollectionDialog by rememberSaveable { mutableStateOf(false) }
    var showTagDialog by rememberSaveable { mutableStateOf(false) }
    var showNoteDialog by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val toggleReadLater: () -> Unit = {
        val queued = (state as? LoadState.Ready)?.value?.readLaterPosition != null
        scope.launch {
            if (queued) onRemoveFromReadLater() else onAddToReadLater()
            Unit
        }
    }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        bottomBar = {
            val paper = (state as? LoadState.Ready)?.value
            val manifestation = remember(paper?.manifestations) {
                paper?.manifestations?.firstOrNull {
                    it.source.equals("arxiv", ignoreCase = true)
                }
            }
            if (paper != null && manifestation != null) {
                Surface(
                    modifier = Modifier.paperTopRule(),
                    color = PaperTheme.tokens.surface,
                    tonalElevation = 0.dp,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        MobileReadAction(
                            workId = paper.id,
                            paperTitle = paper.title,
                            themePreset = themePreset,
                            themeKey = themeKey,
                            themeMode = themeMode,
                            showImagesInDescription = showImagesInDescription,
                            manifestationId = manifestation.id,
                        )
                    }
                }
            }
        },
        topBar = {
            TopAppBar(
                modifier = Modifier.paperScrolledHeaderRule(scrollBehavior),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        PaperIcon(PaperIconKey.BACK, contentDescription = stringResource(R.string.back))
                    }
                },
                title = { PaperAppBarTitle(stringResource(R.string.paper_detail_title)) },
                actions = {
                    val paper = (state as? LoadState.Ready)?.value
                    if (paper != null) {
                        PaperActionsMenu(
                            paper = paper,
                            onManageCollections = { showCollectionDialog = true },
                            onRequestRemove = {
                                removalErrorRes = null
                                showRemovalDialog = true
                            },
                        )
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = topBarColors(),
            )
        },
        containerColor = PaperTheme.tokens.canvas,
    ) { padding ->
        when (state) {
            LoadState.Loading -> PaperStatePanel(
                title = stringResource(R.string.library_loading_title),
                loading = true,
                modifier = Modifier.fillMaxSize().padding(padding),
            )

            LoadState.Failed -> PaperStatePanel(
                title = stringResource(R.string.data_error_title),
                body = stringResource(R.string.data_error_body),
                icon = PaperIconKey.ERROR,
                modifier = Modifier.fillMaxSize().padding(padding),
            )

            is LoadState.Ready -> if (state.value == null) {
                PaperStatePanel(
                    title = stringResource(R.string.paper_not_found_title),
                    body = stringResource(R.string.paper_not_found_body),
                    icon = PaperIconKey.ERROR,
                    actionLabel = stringResource(R.string.back),
                    onAction = onBack,
                    modifier = Modifier.fillMaxSize().padding(padding),
                )
            } else {
                PaperDetailContent(
                    paper = state.value,
                    assignedCollections = (collections as? LoadState.Ready)?.value
                        ?.filter { it.id in state.value.collectionIds }
                        .orEmpty(),
                    themePreset = themePreset,
                    themeKey = themeKey,
                    themeMode = themeMode,
                    showImagesInDescription = showImagesInDescription,
                    padding = padding,
                    downloadTasks = downloadTasks,
                    requestingManifestations = requestingManifestations,
                    failedManifestations = failedManifestations,
                    readableCacheReadiness = readableCacheReadiness,
                    onStatusChange = onStatusChange,
                    onManageCollections = { showCollectionDialog = true },
                    onEditTags = { showTagDialog = true },
                    onEditNote = { showNoteDialog = true },
                    onToggleReadLater = toggleReadLater,
                    onRepairSavedPaper = onRepairSavedPaper,
                    onRequestDownload = onRequestDownload,
                    onGetDownloadedPaper = onGetDownloadedPaper,
                    onLoadReadablePaper = onLoadReadablePaper,
                    onReadReadableAsset = onReadReadableAsset,
                    onDeleteDownload = onDeleteDownload,
                    showCitations = showCitations,
                    onOpenRelated = onOpenRelated,
                    openAccessPdf = openAccessPdf,
                    onFindOpenAccessPdf = onFindOpenAccessPdf,
                )
            }
        }
    }
    if (showRemovalDialog) {
        AlertDialog(
            onDismissRequest = { if (!removing) showRemovalDialog = false },
            title = { Text(stringResource(R.string.remove_paper_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.remove_paper_body))
                    removalErrorRes?.let { errorRes ->
                        Text(stringResource(errorRes), color = PaperTheme.tokens.danger)
                    }
                }
            },
            dismissButton = {
                PaperTextButton(
                    onClick = { showRemovalDialog = false },
                    enabled = !removing,
                ) {
                    Text(stringResource(R.string.cancel))
                }
            },
            confirmButton = {
                PaperTextButton(
                    enabled = !removing,
                    onClick = {
                        scope.launch {
                            removing = true
                            removalErrorRes = null
                            try {
                                when (onRemove()) {
                                    RemovePaperResult.Removed,
                                    RemovePaperResult.NotFound,
                                    -> {
                                        showRemovalDialog = false
                                        onRemoved()
                                    }

                                    RemovePaperResult.HasLocalArtifacts -> {
                                        removalErrorRes = R.string.remove_paper_has_local_files
                                    }

                                    RemovePaperResult.HasActiveTasks -> {
                                        removalErrorRes = R.string.remove_paper_has_active_tasks
                                    }
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                removalErrorRes = R.string.remove_paper_failed
                            } finally {
                                removing = false
                            }
                        }
                    },
                ) {
                    if (removing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = PaperTheme.tokens.ink,
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.size(8.dp))
                    }
                    Text(stringResource(R.string.remove_paper_confirm), color = PaperTheme.tokens.danger)
                }
            },
        )
    }
    val paper = (state as? LoadState.Ready)?.value
    if (showCollectionDialog && paper != null) {
        CollectionAssignmentDialog(
            paper = paper,
            collections = collections,
            onDismiss = { showCollectionDialog = false },
            onSave = onSetCollections,
        )
    }
    if (showTagDialog && paper != null) {
        PaperTagEditorDialog(
            paperTags = paper.tags,
            allTags = tags,
            onDismiss = { showTagDialog = false },
            onAdd = onAddTag,
            onRemove = onRemoveTag,
        )
    }
    if (showNoteDialog && paper != null) {
        PaperNoteEditorDialog(
            note = paper.paperNote,
            onDismiss = { showNoteDialog = false },
            onSave = onSetPaperNote,
        )
    }
}

@Composable
private fun PaperDetailContent(
    paper: PaperUi,
    assignedCollections: List<PaperCollectionUi>,
    themePreset: PaperThemePreset,
    themeKey: String,
    themeMode: PaperThemeMode,
    showImagesInDescription: Boolean,
    padding: PaddingValues,
    downloadTasks: List<PaperTask>,
    requestingManifestations: Set<String>,
    failedManifestations: Set<String>,
    readableCacheReadiness: Map<String, dev.paperreader.logic.reader.ReadablePaperCacheReadiness>,
    onStatusChange: (ReadingStatus) -> Unit,
    onManageCollections: () -> Unit,
    onEditTags: () -> Unit,
    onEditNote: () -> Unit,
    onToggleReadLater: () -> Unit,
    onRepairSavedPaper: (String) -> Unit,
    onRequestDownload: (String) -> Unit,
    onGetDownloadedPaper: suspend (String) -> DownloadedPaper?,
    onLoadReadablePaper: suspend (String, String?) -> ReadablePaperResult,
    onReadReadableAsset: suspend (ReadablePaperDocument, String) -> ByteArray?,
    onDeleteDownload: suspend (String) -> DeleteDownloadResult,
    showCitations: Boolean,
    onOpenRelated: (PaperRelation) -> Unit,
    openAccessPdf: OpenAccessPdfSection,
    onFindOpenAccessPdf: () -> Unit,
) {
    var abstractExpanded by rememberSaveable(paper.id) { mutableStateOf(false) }
    val tasksByManifestation = remember(downloadTasks) {
        downloadTasks.associateBy(PaperTask::targetKey)
    }
    val primaryReadableManifestation = remember(paper.manifestations) {
        paper.manifestations.firstOrNull { it.source.equals("arxiv", ignoreCase = true) }
    }
    val secondaryIdentifiers = remember(paper.identifiers) {
        paper.identifiers.filterNot { it.type == IdentifierType.DOI }
    }
    val hasOpenAccessPdf = remember(paper.manifestations) {
        paper.manifestations.any { it.pdfUrl.isSafeHttpsPdfUrl() }
    }
    LaunchedEffect(paper.id, hasOpenAccessPdf) {
        if (!hasOpenAccessPdf) onRepairSavedPaper(paper.id)
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(contentType = "identity") {
            PaperIdentityBlock(
                source = paper.sources.joinToString { it.displayProviderName() }.ifBlank { null },
                year = (paper.publishedDate?.year ?: paper.publicationYear)?.toString(),
                identifier = null,
                title = paper.title,
                authors = paperAuthorSummary(paper.authors),
                doi = paper.identifiers.firstOrNull { it.type == IdentifierType.DOI }?.value,
            )
            if (assignedCollections.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = stringResource(R.string.manage_collections),
                            onClick = onManageCollections,
                        )
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PaperIcon(
                        PaperIconKey.FOLDER,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = PaperTheme.tokens.inkMuted,
                    )
                    Text(
                        text = assignedCollections.joinToString(" · ") { it.name },
                        style = MaterialTheme.typography.labelLarge,
                        color = PaperTheme.tokens.inkMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (paper.subjects.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = paper.subjects.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = PaperTheme.tokens.inkMuted,
                )
            }
        }
        item(contentType = "tags") {
            PaperDetailTags(tags = paper.tags, onEdit = onEditTags)
        }
        item(contentType = "note") {
            PaperDetailNote(note = paper.paperNote, onEdit = onEditNote)
        }
        item(contentType = "read-later") {
            PaperDetailReadLater(queued = paper.readLaterPosition != null, onToggle = onToggleReadLater)
        }
        item(contentType = "abstract") {
            PaperSurface {
                PaperSectionHeader(
                    title = stringResource(R.string.abstract_title),
                    action = if (paper.abstractText != null && paper.abstractText.length > 600) {
                        {
                            PaperTextButton(onClick = { abstractExpanded = !abstractExpanded }) {
                                Text(
                                    stringResource(
                                        if (abstractExpanded) R.string.abstract_collapse else R.string.abstract_expand,
                                    ),
                                    color = PaperTheme.tokens.ink,
                                )
                            }
                        }
                    } else {
                        null
                    },
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = paper.abstractText ?: stringResource(R.string.abstract_missing),
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (paper.abstractText == null) PaperTheme.tokens.inkMuted else PaperTheme.tokens.ink,
                    maxLines = if (abstractExpanded) Int.MAX_VALUE else 8,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        item(contentType = "reading-status") {
            ReadingStatusSection(
                status = paper.status,
                progress = paper.progress,
                onStatusChange = onStatusChange,
            )
        }
        if (showCitations) {
            item(contentType = "section-header") { PaperSectionHeader(stringResource(R.string.related_section_title)) }
            item(contentType = "citations") {
                PaperSurface(contentPadding = PaddingValues(0.dp)) {
                    PaperPreferenceRow(
                        title = stringResource(R.string.related_references_title),
                        onClick = { onOpenRelated(PaperRelation.REFERENCES) },
                    )
                    HorizontalDivider(thickness = 1.dp, color = PaperTheme.tokens.border.copy(alpha = 0.24f))
                    PaperPreferenceRow(
                        title = stringResource(R.string.related_citations_title),
                        onClick = { onOpenRelated(PaperRelation.CITATIONS) },
                    )
                }
            }
        }
        item(contentType = "section-header") { PaperSectionHeader(stringResource(R.string.manifestations_title)) }
        if (openAccessPdf.isVisibleFor(paper)) {
            item(contentType = "open-access") {
                OpenAccessPdfCard(
                    state = openAccessPdf.state,
                    canFind = paper.canFindOpenAccessPdf(openAccessPdf.lookupTypes),
                    onFind = onFindOpenAccessPdf,
                )
            }
        }
        if (paper.manifestations.isEmpty()) {
            item(contentType = "state-message") {
                Text(stringResource(R.string.manifestations_missing), color = PaperTheme.tokens.inkMuted)
            }
        } else {
            items(
                items = paper.manifestations,
                key = ManifestationUi::id,
                contentType = { "manifestation-card" },
            ) { manifestation ->
                ManifestationCard(
                    workId = paper.id,
                    paperTitle = paper.title,
                    themePreset = themePreset,
                    themeKey = themeKey,
                    themeMode = themeMode,
                    showImagesInDescription = showImagesInDescription,
                    manifestation = manifestation,
                    readableCacheReadiness = readableCacheReadiness[manifestation.id],
                    task = tasksByManifestation[manifestation.id],
                    requesting = manifestation.id in requestingManifestations,
                    requestFailed = manifestation.id in failedManifestations,
                    showMobileReadAction = manifestation.id != primaryReadableManifestation?.id,
                    onRequestDownload = { onRequestDownload(manifestation.id) },
                    onGetDownloadedPaper = { onGetDownloadedPaper(manifestation.id) },
                    onLoadReadablePaper = { retainDocumentSha256 ->
                        onLoadReadablePaper(manifestation.id, retainDocumentSha256)
                    },
                    onReadReadableAsset = onReadReadableAsset,
                    onDeleteDownload = { onDeleteDownload(manifestation.id) },
                )
            }
        }
        if (secondaryIdentifiers.isNotEmpty()) {
            item(contentType = "section-header") { PaperSectionHeader(stringResource(R.string.identifiers_title)) }
            item(contentType = "identifiers") {
                PaperSurface(contentPadding = PaddingValues(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        secondaryIdentifiers.forEach { identifier ->
                            Text(
                                text = if (identifier.type == IdentifierType.PROVIDER) {
                                    stringResource(
                                        R.string.provider_record_identifier,
                                        identifier.authority.orEmpty().displayProviderName(),
                                        identifier.value,
                                    )
                                } else {
                                    identifier.displayValue()
                                },
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }
    }
}
