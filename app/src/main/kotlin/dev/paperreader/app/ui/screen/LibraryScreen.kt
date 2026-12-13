package dev.paperreader.app.ui.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import dev.paperreader.app.R
import dev.paperreader.app.ui.components.paperTextFieldColors
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.components.PaperAppBarTitle
import dev.paperreader.app.ui.components.PaperLabel
import dev.paperreader.app.ui.components.PaperSectionHeader
import dev.paperreader.app.ui.components.PaperStatePanel
import dev.paperreader.app.ui.model.PaperUi
import dev.paperreader.app.ui.model.PaperCollectionUi
import dev.paperreader.app.ui.model.LibraryLayout
import dev.paperreader.app.ui.model.LibrarySortOrder
import dev.paperreader.app.ui.model.LibraryStatusFilter
import dev.paperreader.app.ui.model.filterAndSortLibrary
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.app.ui.theme.PaperIcon
import dev.paperreader.app.ui.theme.PaperIconKey
import dev.paperreader.logic.domain.ReadingStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    state: LibraryUiState,
    onAction: (LibraryAction) -> Unit,
    onOpenPaper: (String) -> Unit,
    onDiscover: () -> Unit,
    onReadPaper: (PaperUi) -> Unit = { onOpenPaper(it.id) },
) {
    val grid = state.layout == LibraryLayout.GRID
    val focusManager = LocalFocusManager.current
    var searchVisible by rememberSaveable { mutableStateOf(false) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    val papers = (state.papers as? LoadState.Ready)?.value.orEmpty()
    val visiblePapers = remember(
        papers,
        state.query,
        state.statusFilter,
        state.sortOrder,
        state.selectedCollectionId,
    ) {
        papers.filterAndSortLibrary(
            state.query,
            state.statusFilter,
            state.sortOrder,
            state.selectedCollectionId,
        )
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { PaperAppBarTitle(stringResource(R.string.library_title)) },
                actions = {
                    if (papers.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                searchVisible = !searchVisible
                                if (!searchVisible) {
                                    focusManager.clearFocus()
                                    onAction(LibraryAction.SetQuery(""))
                                }
                            },
                            modifier = Modifier.size(48.dp),
                        ) {
                            PaperIcon(
                                PaperIconKey.SEARCH,
                                contentDescription = stringResource(
                                    if (searchVisible) R.string.library_search_close else R.string.library_search_open,
                                ),
                            )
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
                                onAction(LibraryAction.SetLayout(if (grid) LibraryLayout.LIST else LibraryLayout.GRID))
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
                    if (visiblePapers.isEmpty()) {
                        PaperStatePanel(
                            title = stringResource(R.string.library_no_matches_title),
                            body = stringResource(R.string.library_no_matches_body),
                            icon = PaperIconKey.SEARCH,
                            modifier = Modifier.weight(1f),
                        )
                    } else if (grid) {
                        LibraryGrid(
                            papers = visiblePapers,
                            padding = PaddingValues(0.dp),
                            onOpenPaper = onOpenPaper,
                            onReadPaper = onReadPaper,
                            totalCount = papers.size,
                        )
                    } else {
                        LibraryList(
                            papers = visiblePapers,
                            padding = PaddingValues(0.dp),
                            onOpenPaper = onOpenPaper,
                            onReadPaper = onReadPaper,
                            totalCount = papers.size,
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
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val collectionRowState = rememberLazyListState()
    val statusCounts = remember(papers) {
        var unread = 0
        var reading = 0
        var finished = 0
        var annotated = 0
        papers.forEach { paper ->
            when (paper.status) {
                ReadingStatus.UNREAD -> unread += 1
                ReadingStatus.READING -> reading += 1
                ReadingStatus.FINISHED -> finished += 1
            }
            if (paper.annotationCount > 0) annotated += 1
        }
        mapOf(
            LibraryStatusFilter.ALL to papers.size,
            LibraryStatusFilter.UNREAD to unread,
            LibraryStatusFilter.READING to reading,
            LibraryStatusFilter.FINISHED to finished,
            LibraryStatusFilter.ANNOTATED to annotated,
        )
    }
    val showCollectionsFade by remember(collectionRowState) {
        derivedStateOf { collectionRowState.canScrollForward }
    }
    LaunchedEffect(searchVisible) {
        if (searchVisible) focusRequester.requestFocus()
    }
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (searchVisible) {
            OutlinedTextField(
                colors = paperTextFieldColors(),
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focusRequester),
                singleLine = true,
                label = { Text(stringResource(R.string.library_search_label)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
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
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LibraryStatusFilter.entries.forEach { option ->
                LibraryStatusButton(
                    text = stringResource(
                        R.string.library_filter_with_count,
                        libraryStatusFilterLabel(option),
                        statusCounts.getValue(option),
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
                Box(modifier = Modifier.fillMaxWidth()) {
                    LazyRow(
                        modifier = Modifier.selectableGroup(),
                        state = collectionRowState,
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item(key = "all-collections", contentType = "collection-chip") {
                            LibraryStatusButton(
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
                            LibraryStatusButton(
                                text = collection.name,
                                selected = selectedCollectionId == collection.id,
                                onClick = { onCollectionChange(collection.id) },
                            )
                        }
                    }
                    if (showCollectionsFade) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                                .width(32.dp)
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(Color.Transparent, PaperTheme.tokens.canvas),
                                    ),
                                ),
                        )
                    }
                }
            }
        }
    }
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
private fun LibraryStatusButton(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val tokens = PaperTheme.tokens
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(tokens.cornerRadius),
            color = if (selected) tokens.primaryContainer else tokens.surface,
            contentColor = if (selected) tokens.onPrimaryContainer else tokens.ink,
            border = BorderStroke(tokens.borderWidth.coerceAtLeast(1.dp), tokens.border),
            tonalElevation = 0.dp,
        ) {
            Text(
                text = text,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
private fun LibraryList(
    papers: List<PaperUi>,
    padding: PaddingValues,
    onOpenPaper: (String) -> Unit,
    onReadPaper: (PaperUi) -> Unit,
    totalCount: Int,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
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
    papers: List<PaperUi>,
    padding: PaddingValues,
    onOpenPaper: (String) -> Unit,
    onReadPaper: (PaperUi) -> Unit,
    totalCount: Int,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 152.dp),
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 32.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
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
    },
)
