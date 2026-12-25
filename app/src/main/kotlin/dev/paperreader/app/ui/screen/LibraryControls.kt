package dev.paperreader.app.ui.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.paperreader.app.R
import dev.paperreader.app.ui.components.PaperFilterChip
import dev.paperreader.app.ui.components.paperTextFieldColors
import dev.paperreader.app.ui.components.paperTrailingScrollFade
import dev.paperreader.app.ui.model.LibraryStatusFilter
import dev.paperreader.app.ui.model.PaperCollectionUi
import dev.paperreader.app.ui.model.PaperTagUi
import dev.paperreader.app.ui.model.LibraryResultsCache
import androidx.compose.ui.semantics.Role
import dev.paperreader.app.ui.model.PaperUi
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.theme.PaperIcon
import dev.paperreader.app.ui.theme.PaperIconKey
import dev.paperreader.app.ui.theme.PaperTheme

@Composable
internal fun LibraryControls(
    papers: List<PaperUi>,
    resultsCache: LibraryResultsCache,
    searchVisible: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    statusFilter: LibraryStatusFilter,
    onStatusFilterChange: (LibraryStatusFilter) -> Unit,
    collections: LoadState<List<PaperCollectionUi>>,
    selectedCollectionId: Long?,
    onCollectionChange: (Long?) -> Unit,
    selectedTagIds: Set<Long>,
    onTagFilterChange: (Set<Long>) -> Unit,
) {
    val counts = remember(papers) { resultsCache.statusCounts(papers) }
    val tagChoices = remember(papers) { resultsCache.tagChoices(papers) }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val statusRowState = rememberLazyListState()
    val collectionRowState = rememberLazyListState()
    val tagRowState = rememberLazyListState()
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
        if (tagChoices.isNotEmpty()) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup()
                    .paperTrailingScrollFade(tagRowState, PaperTheme.tokens.canvas),
                state = tagRowState,
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "all-tags", contentType = "tag-chip") {
                    PaperFilterChip(
                        text = stringResource(R.string.library_tags_all),
                        selected = selectedTagIds.isEmpty(),
                        onClick = { onTagFilterChange(emptySet()) },
                        role = Role.RadioButton,
                    )
                }
                items(
                    items = tagChoices,
                    key = PaperTagUi::id,
                    contentType = { "tag-chip" },
                ) { tag ->
                    PaperFilterChip(
                        text = tag.name,
                        selected = tag.id in selectedTagIds,
                        onClick = {
                            onTagFilterChange(
                                if (tag.id in selectedTagIds) selectedTagIds - tag.id else selectedTagIds + tag.id,
                            )
                        },
                        role = Role.Checkbox,
                    )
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
