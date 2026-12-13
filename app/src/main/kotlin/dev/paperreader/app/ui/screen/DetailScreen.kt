package dev.paperreader.app.ui.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.paperreader.app.ui.theme.PaperThemeMode
import dev.paperreader.app.ui.theme.PaperThemePreset
import dev.paperreader.app.R
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.components.PaperAppBarTitle
import dev.paperreader.app.ui.components.PaperIdentityBlock
import dev.paperreader.app.ui.components.PaperLabel
import dev.paperreader.app.ui.components.PaperSectionHeader
import dev.paperreader.app.ui.components.PaperStatePanel
import dev.paperreader.app.ui.components.PaperSurface
import dev.paperreader.app.ui.components.PaperTextButton
import dev.paperreader.app.ui.components.paperTopRule
import dev.paperreader.app.ui.model.ManifestationUi
import dev.paperreader.app.ui.model.PaperCollectionUi
import dev.paperreader.app.ui.model.PaperUi
import dev.paperreader.app.ui.model.displayValue
import dev.paperreader.app.ui.model.displayProviderName
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.app.ui.theme.PaperIcon
import dev.paperreader.app.ui.theme.PaperIconKey
import dev.paperreader.logic.domain.ReadingStatus
import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.repository.RemovePaperResult
import dev.paperreader.logic.domain.repository.SetPaperCollectionsResult
import dev.paperreader.logic.reader.ReadablePaperFailure
import dev.paperreader.logic.reader.ReadablePaperDocument
import dev.paperreader.logic.reader.ReadablePaperResult
import dev.paperreader.logic.task.DeleteDownloadResult
import dev.paperreader.logic.task.DownloadedPaper
import dev.paperreader.logic.task.PaperTask
import java.util.concurrent.CancellationException
import kotlinx.coroutines.launch


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    state: LoadState<PaperUi?>,
    collections: LoadState<List<PaperCollectionUi>> = LoadState.Loading,
    themePreset: PaperThemePreset = PaperThemePreset.NEOBRUTALISM,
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
    onRemoved: () -> Unit,
) {
    var showRemovalDialog by rememberSaveable { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    var removalErrorRes by rememberSaveable { mutableStateOf<Int?>(null) }
    var showCollectionDialog by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Scaffold(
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
                    color = PaperTheme.tokens.canvas,
                    tonalElevation = 2.dp,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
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
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = PaperTheme.tokens.canvas,
                    titleContentColor = PaperTheme.tokens.ink,
                    navigationIconContentColor = PaperTheme.tokens.ink,
                    actionIconContentColor = PaperTheme.tokens.ink,
                ),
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
                    onRepairSavedPaper = onRepairSavedPaper,
                    onRequestDownload = onRequestDownload,
                    onGetDownloadedPaper = onGetDownloadedPaper,
                    onLoadReadablePaper = onLoadReadablePaper,
                    onReadReadableAsset = onReadReadableAsset,
                    onDeleteDownload = onDeleteDownload,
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
                    Text(stringResource(R.string.remove_paper_confirm))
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
    onRepairSavedPaper: (String) -> Unit,
    onRequestDownload: (String) -> Unit,
    onGetDownloadedPaper: suspend (String) -> DownloadedPaper?,
    onLoadReadablePaper: suspend (String, String?) -> ReadablePaperResult,
    onReadReadableAsset: suspend (ReadablePaperDocument, String) -> ByteArray?,
    onDeleteDownload: suspend (String) -> DeleteDownloadResult,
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
    LaunchedEffect(paper.id, paper.manifestations.isEmpty()) {
        if (paper.manifestations.isEmpty()) onRepairSavedPaper(paper.id)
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
                identifier = paper.primaryIdentifier
                    ?.takeUnless { it.type == IdentifierType.DOI }
                    ?.displayValue(),
                title = paper.title,
                authors = paper.authors.take(2).joinToString().ifBlank {
                    stringResource(R.string.unknown_authors)
                }.let { shown ->
                    if (paper.authors.size > 2) {
                        stringResource(R.string.authors_and_more, shown, paper.authors.size - 2)
                    } else {
                        shown
                    }
                },
                doi = paper.identifiers.firstOrNull { it.type == IdentifierType.DOI }?.value,
            )
            if (assignedCollections.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(
                        items = assignedCollections,
                        key = PaperCollectionUi::id,
                        contentType = { "collection-label" },
                    ) { collection ->
                        PaperLabel(collection.name)
                    }
                }
            }
            if (paper.subjects.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(
                        items = paper.subjects,
                        key = { it },
                        contentType = { "subject-label" },
                    ) { subject -> PaperLabel(subject) }
                }
            }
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
        item(contentType = "reading-status") { ReadingStatusCard(paper.status, onStatusChange) }
        item(contentType = "section-header") { PaperSectionHeader(stringResource(R.string.manifestations_title)) }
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

@Composable
private fun ReadingStatusCard(
    status: ReadingStatus,
    onStatusChange: (ReadingStatus) -> Unit,
) {
    PaperSurface(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)) {
        Text(
            text = stringResource(R.string.reading_status_title),
            style = MaterialTheme.typography.labelLarge,
            color = PaperTheme.tokens.inkMuted,
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ReadingStatus.entries.forEach { option ->
                val selected = option == status
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .selectable(
                            selected = selected,
                            onClick = { if (!selected) onStatusChange(option) },
                            role = Role.RadioButton,
                        ),
                    shape = RoundedCornerShape(PaperTheme.tokens.cornerRadius),
                    color = if (selected) PaperTheme.tokens.primaryContainer else PaperTheme.tokens.surface,
                    contentColor = if (selected) PaperTheme.tokens.onPrimaryContainer else PaperTheme.tokens.ink,
                    border = BorderStroke(
                        PaperTheme.tokens.borderWidth.coerceAtLeast(1.dp),
                        PaperTheme.tokens.border,
                    ),
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = readingStatusLabel(option),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun readingStatusLabel(status: ReadingStatus): String = stringResource(
    when (status) {
        ReadingStatus.UNREAD -> R.string.status_unread
        ReadingStatus.READING -> R.string.status_reading
        ReadingStatus.FINISHED -> R.string.status_finished
    },
)
