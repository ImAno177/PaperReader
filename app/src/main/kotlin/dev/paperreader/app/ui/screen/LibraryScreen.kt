package dev.paperreader.app.ui.screen

import androidx.compose.foundation.background
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.LocalBackgroundTextMeasurementExecutor
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.FrameRateCategory
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.preferredFrameRate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.paperreader.app.R
import dev.paperreader.app.library.PaperRemovalQueue
import dev.paperreader.app.ui.components.PaperAppBarTitle
import dev.paperreader.app.ui.components.PaperLabel
import dev.paperreader.app.ui.components.PaperStatePanel
import dev.paperreader.app.ui.model.LibraryLayout
import dev.paperreader.app.ui.model.LibrarySortOrder
import dev.paperreader.app.ui.model.LibraryStatusFilter
import dev.paperreader.app.ui.model.LibraryResults
import dev.paperreader.app.ui.model.LibraryResultsCache
import dev.paperreader.app.ui.model.PaperUi
import dev.paperreader.app.ui.model.continueReadingCandidate
import dev.paperreader.app.ui.model.filterLibrary
import dev.paperreader.app.ui.model.readingTarget
import dev.paperreader.app.ui.model.sortedLibrary
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.theme.PaperIcon
import dev.paperreader.app.ui.theme.PaperIconKey
import dev.paperreader.app.ui.theme.PaperTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    state: LibraryUiState,
    onAction: (LibraryAction) -> Unit,
    onOpenPaper: (String) -> Unit,
    onDiscover: () -> Unit,
    onImportPdf: () -> Unit,
    onReadPaper: (PaperUi) -> Unit = { onOpenPaper(it.id) },
    onContinueReading: (PaperUi) -> Unit = onReadPaper,
    resultsCache: LibraryResultsCache = remember { LibraryResultsCache() },
) {
    val grid = state.layout == LibraryLayout.GRID
    val focusManager = LocalFocusManager.current
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    var searchVisible by rememberSaveable { mutableStateOf(state.query.isNotEmpty()) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    val papers = (state.papers as? LoadState.Ready)?.value.orEmpty()
    val visiblePapers = visibleLibraryPapers(papers, state, resultsCache)
    val firstVisibleId = visiblePapers?.firstOrNull()?.id
    val continuePaper = remember(
        papers, firstVisibleId, state.query, state.statusFilter, state.selectedCollectionId, state.selectedTagIds,
    ) {
        val browsing = state.query.isBlank() && state.statusFilter == LibraryStatusFilter.ALL &&
            state.selectedCollectionId == null && state.selectedTagIds.isEmpty()
        papers.takeIf { browsing && it.size > 1 }?.continueReadingCandidate()?.takeIf { paper ->
            paper.id != firstVisibleId || paper.readingTarget(resume = true) != paper.readingTarget(resume = false)
        }
    }
    val (browsingList, browsingGrid) = key(state.sortOrder) {
        rememberLazyListState() to rememberLazyGridState()
    }
    val filtered = state.query.isNotBlank() || state.statusFilter != LibraryStatusFilter.ALL ||
        state.selectedCollectionId != null || state.selectedTagIds.isNotEmpty()
    val (listState, gridState) = if (filtered) {
        key(state.query.trim(), state.statusFilter, state.selectedCollectionId, state.selectedTagIds, state.sortOrder) {
            rememberLazyListState() to rememberLazyGridState()
        }
    } else {
        browsingList to browsingGrid
    }

    fun closeSearch() {
        focusManager.clearFocus()
        searchVisible = false
        onAction(LibraryAction.SetQuery(""))
    }
    var selection by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val selectedIds = remember(selection) { selection.toSet() }
    var addingToCollection by rememberSaveable { mutableStateOf(false) }
    var selectionDialog by rememberSaveable { mutableStateOf<LibrarySelectionDialog?>(null) }
    fun toggleSelection(paper: PaperUi) {
        selection = ArrayList(if (paper.id in selectedIds) selection - paper.id else selection + paper.id)
    }
    BackHandler(enabled = searchVisible && papers.isNotEmpty() && selectedIds.isEmpty()) { closeSearch() }
    BackHandler(enabled = selectedIds.isNotEmpty()) { selection = arrayListOf() }
    LaunchedEffect(state.papers) {
        if (selection.isEmpty()) return@LaunchedEffect
        val ready = (state.papers as? LoadState.Ready)?.value ?: return@LaunchedEffect
        val present = ready.mapTo(HashSet()) { it.id }
        if (selection.any { it !in present }) selection = ArrayList(selection.filter { it in present })
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val addFailedMessage = stringResource(R.string.library_add_to_collection_failed)
    LaunchedEffect(state.collectionAddFailed) {
        if (!state.collectionAddFailed) return@LaunchedEffect
        try {
            snackbarHostState.showSnackbar(addFailedMessage)
        } finally {
            onAction(LibraryAction.DismissCollectionAddFailure)
        }
    }
    val pendingRemoval = state.pendingRemoval
    val removedText = pendingRemoval?.let { batch ->
        pluralStringResource(R.plurals.library_removed_count, batch.ids.size, batch.ids.size)
    }.orEmpty()
    val undoLabel = stringResource(R.string.library_undo)
    LaunchedEffect(pendingRemoval?.token) {
        val batch = pendingRemoval ?: return@LaunchedEffect
        val windowEnd = launch {
            delay(PaperRemovalQueue.UNDO_WINDOW_MILLIS)
            snackbarHostState.currentSnackbarData?.dismiss()
        }
        val result = snackbarHostState.showSnackbar(
            message = removedText,
            actionLabel = undoLabel,
            duration = SnackbarDuration.Indefinite,
        )
        windowEnd.cancel()
        if (result == SnackbarResult.ActionPerformed) {
            onAction(LibraryAction.UndoRemoval(batch.token))
        } else {
            onAction(LibraryAction.CommitRemoval(batch.token))
        }
    }
    val noticeText = state.notice?.let { libraryNoticeText(it) }.orEmpty()
    LaunchedEffect(state.notice) {
        if (state.notice == null) return@LaunchedEffect
        try {
            snackbarHostState.showSnackbar(noticeText)
        } finally {
            onAction(LibraryAction.DismissNotice)
        }
    }
    selectionDialog?.let { dialog ->
        val ids = selectedIds.toList()
        fun finishSelectionAction(action: LibraryAction) {
            onAction(action)
            selectionDialog = null
            selection = arrayListOf()
        }
        when (dialog) {
            LibrarySelectionDialog.REMOVE -> RemoveSelectedDialog(
                count = ids.size,
                onConfirm = { finishSelectionAction(LibraryAction.RemoveSelected(ids)) },
                onDismiss = { selectionDialog = null },
            )
            LibrarySelectionDialog.ADD_TAGS -> AddTagsDialog(
                count = ids.size,
                onAdd = { name -> finishSelectionAction(LibraryAction.AddTagToSelected(ids, name)) },
                onDismiss = { selectionDialog = null },
            )
            LibrarySelectionDialog.SET_STATUS -> SetStatusDialog(
                onPick = { status -> finishSelectionAction(LibraryAction.SetStatusForSelected(ids, status)) },
                onDismiss = { selectionDialog = null },
            )
        }
    }
    if (addingToCollection) {
        AddToCollectionDialog(
            collections = (state.collections as? LoadState.Ready)?.value.orEmpty(),
            onPick = { collectionId ->
                onAction(LibraryAction.AddToCollection(papers.filter { it.id in selectedIds }, collectionId))
                addingToCollection = false
                selection = arrayListOf()
            },
            onDismiss = { addingToCollection = false },
        )
    }
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (selectedIds.isNotEmpty()) {
                LibrarySelectionTopBar(
                    count = selectedIds.size,
                    onAddToCollection = { addingToCollection = true },
                    onAddTags = { selectionDialog = LibrarySelectionDialog.ADD_TAGS },
                    onSetStatus = { selectionDialog = LibrarySelectionDialog.SET_STATUS },
                    onRemove = { selectionDialog = LibrarySelectionDialog.REMOVE },
                    onClose = { selection = arrayListOf() },
                )
            } else TopAppBar(
                modifier = Modifier.paperScrolledHeaderRule(scrollBehavior),
                title = { PaperAppBarTitle(stringResource(R.string.library_title)) },
                actions = {
                    if (papers.isNotEmpty()) {
                        val searchActive = searchVisible || state.query.isNotBlank()
                        IconButton(
                            onClick = {
                                if (searchVisible) closeSearch() else searchVisible = true
                            },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(PaperTheme.tokens.cornerRadius))
                                    .background(
                                        if (searchActive) PaperTheme.tokens.primaryContainer else Color.Transparent,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                PaperIcon(
                                    PaperIconKey.SEARCH,
                                    contentDescription = stringResource(
                                        if (searchVisible) R.string.library_search_close else R.string.library_search_open,
                                    ),
                                    tint = if (searchActive) PaperTheme.tokens.onPrimaryContainer else PaperTheme.tokens.ink,
                                )
                            }
                        }
                        Box {
                            IconButton(onClick = { sortMenuExpanded = true }, modifier = Modifier.size(48.dp)) {
                                PaperIcon(PaperIconKey.SORT, contentDescription = stringResource(R.string.sort_library))
                            }
                            DropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false },
                            ) {
                                LibrarySortOrder.entries.forEach { option ->
                                    DropdownMenuItem(
                                        text = { Text(librarySortLabel(option)) },
                                        onClick = {
                                            onAction(LibraryAction.SetSortOrder(option))
                                            sortMenuExpanded = false
                                        },
                                        leadingIcon = {
                                            RadioButton(
                                                selected = option == state.sortOrder,
                                                onClick = null,
                                                colors = RadioButtonDefaults.colors(
                                                    selectedColor = PaperTheme.tokens.ink,
                                                    unselectedColor = PaperTheme.tokens.inkMuted,
                                                ),
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                    if (papers.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                if (grid) {
                                    listState.requestScrollToItem(gridState.firstVisibleItemIndex)
                                    onAction(LibraryAction.SetLayout(LibraryLayout.LIST))
                                } else {
                                    gridState.requestScrollToItem(listState.firstVisibleItemIndex)
                                    onAction(LibraryAction.SetLayout(LibraryLayout.GRID))
                                }
                            },
                            modifier = Modifier.size(48.dp),
                        ) {
                            PaperIcon(
                                key = if (grid) PaperIconKey.LIST else PaperIconKey.GRID,
                                contentDescription = stringResource(if (grid) R.string.show_list else R.string.show_grid),
                            )
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = topBarColors(),
            )
        },
        containerColor = PaperTheme.tokens.canvas,
    ) { padding ->
        when (state.papers) {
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

            is LoadState.Ready -> if (state.papers.value.isEmpty()) {
                PaperStatePanel(
                    title = stringResource(R.string.library_empty_title),
                    body = stringResource(R.string.library_empty_body),
                    icon = PaperIconKey.LIBRARY,
                    actionLabel = stringResource(R.string.find_paper),
                    onAction = onDiscover,
                    secondaryActionLabel = stringResource(R.string.import_local_pdf_action),
                    onSecondaryAction = onImportPdf,
                    modifier = Modifier.fillMaxSize().padding(padding),
                )
            } else {
                Column(modifier = Modifier.fillMaxSize().padding(padding)) {
                    LibraryControls(
                        papers = papers,
                        resultsCache = resultsCache,
                        searchVisible = searchVisible,
                        query = state.query,
                        onQueryChange = { onAction(LibraryAction.SetQuery(it)) },
                        statusFilter = state.statusFilter,
                        onStatusFilterChange = { onAction(LibraryAction.SetStatusFilter(it)) },
                        collections = state.collections,
                        selectedCollectionId = state.selectedCollectionId,
                        onCollectionChange = { onAction(LibraryAction.SetCollection(it)) },
                        selectedTagIds = state.selectedTagIds,
                        onTagFilterChange = { onAction(LibraryAction.SetTagFilter(it)) },
                    )
                    if (visiblePapers == null) {
                        PaperStatePanel(
                            title = stringResource(R.string.library_loading_title),
                            loading = true,
                            modifier = Modifier.weight(1f),
                        )
                    } else if (visiblePapers.isEmpty()) {
                        PaperStatePanel(
                            title = stringResource(R.string.library_no_matches_title),
                            body = stringResource(R.string.library_no_matches_body),
                            icon = PaperIconKey.SEARCH,
                            actionLabel = stringResource(R.string.library_reset_filters),
                            onAction = {
                                searchVisible = false
                                focusManager.clearFocus()
                                onAction(LibraryAction.ClearFilters)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        val executor = remember { Dispatchers.Default.limitedParallelism(1).asExecutor() }
                        CompositionLocalProvider(LocalBackgroundTextMeasurementExecutor provides executor) {
                            if (grid) {
                                LibraryGrid(
                                    scroll = gridState,
                                    papers = visiblePapers,
                                    padding = PaddingValues(0.dp),
                                    onOpenPaper = onOpenPaper,
                                    onReadPaper = onReadPaper,
                                    onContinueReading = onContinueReading,
                                    totalCount = papers.size,
                                    continuePaper = continuePaper,
                                    selectedIds = selectedIds,
                                    onSelect = ::toggleSelection,
                                )
                            } else {
                                LibraryList(
                                    scroll = listState,
                                    papers = visiblePapers,
                                    padding = PaddingValues(0.dp),
                                    onOpenPaper = onOpenPaper,
                                    onReadPaper = onReadPaper,
                                    onContinueReading = onContinueReading,
                                    totalCount = papers.size,
                                    continuePaper = continuePaper,
                                    selectedIds = selectedIds,
                                    onSelect = ::toggleSelection,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun visibleLibraryPapers(papers: List<PaperUi>, state: LibraryUiState, cache: LibraryResultsCache): List<PaperUi>? {
    val query = state.query
    val status = state.statusFilter
    val collection = state.selectedCollectionId
    val tags = state.selectedTagIds
    if (papers.size < 128) {
        val sorted = remember(papers, state.sortOrder) { papers.sortedLibrary(state.sortOrder) }
        return remember(sorted, query, status, collection, tags) { sorted.filterLibrary(query, status, collection, tags) }
    }

    var base by remember(papers, state.sortOrder) { mutableStateOf(cache.base(papers, state.sortOrder)) }
    LaunchedEffect(papers, state.sortOrder) {
        if (base != null) return@LaunchedEffect
        val sorted = withContext(Dispatchers.Default) { LibraryResults(papers.sortedLibrary(state.sortOrder)) }
        cache.storeBase(papers, state.sortOrder, sorted)
        base = sorted
    }
    val source = base ?: return null
    if (source.matches(query, status, collection, tags)) return source.visible
    var results by remember(source, status, collection, tags) {
        mutableStateOf(cache.filtered(source)?.takeIf { it.matches(query, status, collection, tags) })
    }
    LaunchedEffect(source, query, status, collection, tags) {
        val previous = results ?: source
        results = if (previous.matches(query, status, collection, tags)) previous
        else withContext(Dispatchers.Default) { previous.filter(query, status, collection, tags, coroutineContext) }
        results?.let { cache.storeFiltered(source, it) }
    }
    val page = results ?: return null
    return page.visible.takeIf { page.matches(query, status, collection, tags) }
}

@Composable
private fun LibraryList(
    scroll: LazyListState,
    papers: List<PaperUi>,
    padding: PaddingValues,
    onOpenPaper: (String) -> Unit,
    onReadPaper: (PaperUi) -> Unit,
    onContinueReading: (PaperUi) -> Unit,
    totalCount: Int,
    continuePaper: PaperUi?,
    selectedIds: Set<String>,
    onSelect: (PaperUi) -> Unit,
) {
    LazyColumn(
        state = scroll,
        modifier = Modifier.fillMaxSize().padding(padding).preferredFrameRate(FrameRateCategory.High),
        contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        continuePaper?.let { paper ->
            item(contentType = "continue-reading") { ContinueReadingCard(paper) { onContinueReading(paper) } }
        }
        if (papers.size != totalCount) {
            item(contentType = "section-header") { LibraryCountLabel(visibleCount = papers.size, totalCount = totalCount) }
        }
        items(
            items = papers,
            key = PaperUi::id,
            contentType = { "paper-list-card" },
        ) { paper ->
            LibraryListPaperCard(
                paper = paper,
                onOpen = { onOpenPaper(paper.id) },
                onRead = { if (selectedIds.isEmpty()) onReadPaper(paper) else onSelect(paper) },
                selected = paper.id in selectedIds,
                onSelect = { onSelect(paper) },
            )
        }
    }
}

@Composable
private fun LibraryGrid(
    scroll: LazyGridState,
    papers: List<PaperUi>,
    padding: PaddingValues,
    onOpenPaper: (String) -> Unit,
    onReadPaper: (PaperUi) -> Unit,
    onContinueReading: (PaperUi) -> Unit,
    totalCount: Int,
    continuePaper: PaperUi?,
    selectedIds: Set<String>,
    onSelect: (PaperUi) -> Unit,
) {
    LazyVerticalGrid(
        state = scroll,
        columns = GridCells.Adaptive(minSize = 152.dp),
        modifier = Modifier.fillMaxSize().padding(padding).preferredFrameRate(FrameRateCategory.High),
        contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 32.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        continuePaper?.let { paper ->
            item(span = { GridItemSpan(maxLineSpan) }, contentType = "continue-reading") {
                ContinueReadingCard(paper) { onContinueReading(paper) }
            }
        }
        if (papers.size != totalCount) {
            item(span = { GridItemSpan(maxLineSpan) }, contentType = "section-header") {
                LibraryCountLabel(visibleCount = papers.size, totalCount = totalCount)
            }
        }
        items(
            items = papers,
            key = PaperUi::id,
            contentType = { "paper-grid-card" },
        ) { paper ->
            LibraryGridPaperCard(
                paper = paper,
                onOpen = { onOpenPaper(paper.id) },
                onRead = { if (selectedIds.isEmpty()) onReadPaper(paper) else onSelect(paper) },
                selected = paper.id in selectedIds,
                onSelect = { onSelect(paper) },
            )
        }
    }
}

@Composable
private fun LibraryCountLabel(visibleCount: Int, totalCount: Int) {
    PaperLabel(stringResource(R.string.library_filtered_count, visibleCount, totalCount))
}

@Composable
private fun librarySortLabel(sortOrder: LibrarySortOrder): String = stringResource(
    when (sortOrder) {
        LibrarySortOrder.RECENTLY_SAVED -> R.string.sort_recently_saved
        LibrarySortOrder.RECENTLY_READ -> R.string.sort_recently_read
        LibrarySortOrder.TITLE -> R.string.sort_title
        LibrarySortOrder.NEWEST_PUBLICATION -> R.string.sort_newest_publication
    },
)

@Composable
internal fun libraryStatusFilterLabel(filter: LibraryStatusFilter): String = stringResource(
    when (filter) {
        LibraryStatusFilter.ALL -> R.string.filter_all
        LibraryStatusFilter.UNREAD -> R.string.status_unread
        LibraryStatusFilter.READING -> R.string.status_reading
        LibraryStatusFilter.FINISHED -> R.string.status_finished
        LibraryStatusFilter.ANNOTATED -> R.string.filter_annotated
        LibraryStatusFilter.DOWNLOADED -> R.string.filter_downloaded
    },
)
