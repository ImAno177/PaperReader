package dev.paperreader.app.ui.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.paperreader.app.R
import dev.paperreader.app.ui.components.PaperAppBarTitle
import dev.paperreader.app.ui.components.PaperFilterChip
import dev.paperreader.app.ui.components.PaperLabel
import dev.paperreader.app.ui.components.PaperSectionHeader
import dev.paperreader.app.ui.components.PaperStatePanel
import dev.paperreader.app.ui.components.paperTextFieldColors
import dev.paperreader.app.ui.components.paperTrailingScrollFade
import dev.paperreader.app.ui.model.LibraryLayout
import dev.paperreader.app.ui.model.LibrarySortOrder
import dev.paperreader.app.ui.model.LibraryStatusFilter
import dev.paperreader.app.ui.model.LibraryResults
import dev.paperreader.app.ui.model.PaperCollectionUi
import dev.paperreader.app.ui.model.PaperUi
import dev.paperreader.app.ui.model.continueReadingCandidate
import dev.paperreader.app.ui.model.filterLibrary
import dev.paperreader.app.ui.model.statusCounts
import dev.paperreader.app.ui.model.sortedLibrary
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.theme.PaperIcon
import dev.paperreader.app.ui.theme.PaperIconKey
import dev.paperreader.app.ui.theme.PaperTheme
import kotlinx.coroutines.Dispatchers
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
) {
    val grid = state.layout == LibraryLayout.GRID
    val focusManager = LocalFocusManager.current
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    var searchVisible by rememberSaveable { mutableStateOf(state.query.isNotEmpty()) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    val papers = (state.papers as? LoadState.Ready)?.value.orEmpty()
    val visiblePapers = visibleLibraryPapers(papers, state)
    val continuePaper = remember(papers, state.query, state.statusFilter, state.selectedCollectionId) {
        val browsing = state.query.isBlank() && state.statusFilter == LibraryStatusFilter.ALL && state.selectedCollectionId == null
        papers.takeIf { browsing && it.size > 1 }?.continueReadingCandidate()
    }
    val (browsingList, browsingGrid) = key(state.sortOrder) {
        rememberLazyListState() to rememberLazyGridState()
    }
    val filtered = state.query.isNotBlank() || state.statusFilter != LibraryStatusFilter.ALL ||
        state.selectedCollectionId != null
    val (listState, gridState) = if (filtered) {
        key(state.query.trim(), state.statusFilter, state.selectedCollectionId, state.sortOrder) {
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
    BackHandler(enabled = searchVisible && papers.isNotEmpty()) { closeSearch() }
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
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
                        searchVisible = searchVisible,
                        query = state.query,
                        onQueryChange = { onAction(LibraryAction.SetQuery(it)) },
                        statusFilter = state.statusFilter,
                        onStatusFilterChange = { onAction(LibraryAction.SetStatusFilter(it)) },
                        collections = state.collections,
                        selectedCollectionId = state.selectedCollectionId,
                        onCollectionChange = { onAction(LibraryAction.SetCollection(it)) },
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
                    } else if (grid) {
                        LibraryGrid(
                            scroll = gridState,
                            papers = visiblePapers,
                            padding = PaddingValues(0.dp),
                            onOpenPaper = onOpenPaper,
                            onReadPaper = onReadPaper,
                            totalCount = papers.size,
                            continuePaper = continuePaper,
                        )
                    } else {
                        LibraryList(
                            scroll = listState,
                            papers = visiblePapers,
                            padding = PaddingValues(0.dp),
                            onOpenPaper = onOpenPaper,
                            onReadPaper = onReadPaper,
                            totalCount = papers.size,
                            continuePaper = continuePaper,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryControls(
    papers: List<PaperUi>,
    searchVisible: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    statusFilter: LibraryStatusFilter,
    onStatusFilterChange: (LibraryStatusFilter) -> Unit,
    collections: LoadState<List<PaperCollectionUi>>,
    selectedCollectionId: Long?,
    onCollectionChange: (Long?) -> Unit,
) {
    val counts = remember(papers) { papers.statusCounts() }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val statusRowState = rememberLazyListState()
    val collectionRowState = rememberLazyListState()
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AnimatedVisibility(
            visible = searchVisible,
            enter = expandVertically(tween(180, easing = FastOutSlowInEasing)) + fadeIn(tween(160)),
            exit = shrinkVertically(tween(160, easing = FastOutSlowInEasing)) + fadeOut(tween(120)),
        ) {
            LaunchedEffect(Unit) {
                focusRequester.requestFocus()
            }
            OutlinedTextField(
                colors = paperTextFieldColors(),
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focusRequester),
                singleLine = true,
                label = { Text(stringResource(R.string.library_search_label)) },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                leadingIcon = { PaperIcon(PaperIconKey.SEARCH, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            PaperIcon(PaperIconKey.CLOSE, contentDescription = stringResource(R.string.search_clear))
                        }
                    }
                },
            )
        }
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup()
                .paperTrailingScrollFade(statusRowState, PaperTheme.tokens.canvas),
            state = statusRowState,
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(
                items = LibraryStatusFilter.entries,
                key = { it.name },
                contentType = { "status-chip" },
            ) { option ->
                PaperFilterChip(
                    text = stringResource(
                        R.string.library_filter_with_count,
                        libraryStatusFilterLabel(option),
                        counts.getValue(option),
                    ),
                    selected = option == statusFilter,
                    onClick = { onStatusFilterChange(option) },
                )
            }
        }
        when (collections) {
            LoadState.Loading -> LibraryCollectionsStateRow(
                text = stringResource(R.string.collections_loading),
                loading = true,
            )

            LoadState.Failed -> LibraryCollectionsStateRow(
                text = stringResource(R.string.library_collections_unavailable),
                error = true,
            )

            is LoadState.Ready -> if (collections.value.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectableGroup()
                        .paperTrailingScrollFade(collectionRowState, PaperTheme.tokens.canvas),
                    state = collectionRowState,
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "all-collections", contentType = "collection-chip") {
                        PaperFilterChip(
                            text = stringResource(R.string.all_collections),
                            selected = selectedCollectionId == null,
                            onClick = { onCollectionChange(null) },
                        )
                    }
                    items(
                        items = collections.value,
                        key = PaperCollectionUi::id,
                        contentType = { "collection-chip" },
                    ) { collection ->
                        PaperFilterChip(
                            text = collection.name,
                            selected = selectedCollectionId == collection.id,
                            onClick = { onCollectionChange(collection.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun visibleLibraryPapers(papers: List<PaperUi>, state: LibraryUiState): List<PaperUi>? {
    val query = state.query
    val status = state.statusFilter
    val collection = state.selectedCollectionId
    if (papers.size < 128) {
        val sorted = remember(papers, state.sortOrder) { papers.sortedLibrary(state.sortOrder) }
        return remember(sorted, query, status, collection) { sorted.filterLibrary(query, status, collection) }
    }

    var base by remember(papers, state.sortOrder) { mutableStateOf<LibraryResults?>(null) }
    LaunchedEffect(papers, state.sortOrder) {
        base = withContext(Dispatchers.Default) { LibraryResults(papers.sortedLibrary(state.sortOrder)) }
    }
    val source = base ?: return null
    if (source.matches(query, status, collection)) return source.visible
    var results by remember(source, status, collection) { mutableStateOf<LibraryResults?>(null) }
    LaunchedEffect(source, query, status, collection) {
        val previous = results ?: source
        results = if (previous.matches(query, status, collection)) previous
        else withContext(Dispatchers.Default) { previous.filter(query, status, collection, coroutineContext) }
    }
    val page = results ?: return null
    return page.visible.takeIf { page.matches(query, status, collection) }
}

@Composable
private fun LibraryCollectionsStateRow(
    text: String,
    loading: Boolean = false,
    error: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                color = PaperTheme.tokens.ink,
                strokeWidth = 2.dp,
            )
        } else if (error) {
            PaperIcon(PaperIconKey.ERROR, contentDescription = null, tint = PaperTheme.tokens.danger)
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (error) PaperTheme.tokens.danger else PaperTheme.tokens.inkMuted,
        )
    }
}

@Composable
private fun LibraryList(
    scroll: LazyListState,
    papers: List<PaperUi>,
    padding: PaddingValues,
    onOpenPaper: (String) -> Unit,
    onReadPaper: (PaperUi) -> Unit,
    totalCount: Int,
    continuePaper: PaperUi?,
) {
    LazyColumn(
        state = scroll,
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        continuePaper?.let { paper ->
            item(contentType = "continue-reading") { ContinueReadingCard(paper) { onReadPaper(paper) } }
        }
        item(contentType = "section-header") {
            PaperSectionHeader(
                title = stringResource(R.string.library_section_papers),
                action = { LibraryCountLabel(visibleCount = papers.size, totalCount = totalCount) },
            )
        }
        items(
            items = papers,
            key = PaperUi::id,
            contentType = { "paper-list-card" },
        ) { paper ->
            LibraryListPaperCard(
                paper = paper,
                onOpen = { onOpenPaper(paper.id) },
                onRead = { onReadPaper(paper) },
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
    totalCount: Int,
    continuePaper: PaperUi?,
) {
    LazyVerticalGrid(
        state = scroll,
        columns = GridCells.Adaptive(minSize = 152.dp),
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 32.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        continuePaper?.let { paper ->
            item(span = { GridItemSpan(maxLineSpan) }, contentType = "continue-reading") {
                ContinueReadingCard(paper) { onReadPaper(paper) }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }, contentType = "section-header") {
            PaperSectionHeader(
                title = stringResource(R.string.library_section_papers),
                action = { LibraryCountLabel(visibleCount = papers.size, totalCount = totalCount) },
            )
        }
        items(
            items = papers,
            key = PaperUi::id,
            contentType = { "paper-grid-card" },
        ) { paper ->
            LibraryGridPaperCard(
                paper = paper,
                onOpen = { onOpenPaper(paper.id) },
                onRead = { onReadPaper(paper) },
            )
        }
    }
}

@Composable
private fun LibraryCountLabel(visibleCount: Int, totalCount: Int) {
    PaperLabel(
        if (visibleCount == totalCount) {
            pluralStringResource(R.plurals.saved_papers_count, totalCount, totalCount)
        } else {
            stringResource(R.string.library_filtered_count, visibleCount, totalCount)
        },
    )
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
private fun libraryStatusFilterLabel(filter: LibraryStatusFilter): String = stringResource(
    when (filter) {
        LibraryStatusFilter.ALL -> R.string.filter_all
        LibraryStatusFilter.UNREAD -> R.string.status_unread
        LibraryStatusFilter.READING -> R.string.status_reading
        LibraryStatusFilter.FINISHED -> R.string.status_finished
        LibraryStatusFilter.ANNOTATED -> R.string.filter_annotated
        LibraryStatusFilter.DOWNLOADED -> R.string.filter_downloaded
    },
)
