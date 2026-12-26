package dev.paperreader.app.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.paperreader.app.R
import dev.paperreader.app.ui.components.PaperAppBarTitle
import dev.paperreader.app.ui.components.PaperSearchField
import dev.paperreader.app.ui.components.PaperSearchToggle
import dev.paperreader.app.ui.components.PaperStatePanel
import dev.paperreader.app.ui.components.PaperSurface
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.theme.PaperIcon
import dev.paperreader.app.ui.theme.PaperIconKey
import dev.paperreader.app.ui.theme.PaperTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HighlightsScreen(
    state: LoadState<List<HighlightEntry>>,
    onOpenHighlight: (HighlightEntry) -> Unit,
    onBack: () -> Unit,
) {
    var searchVisible by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    fun closeSearch() {
        focusManager.clearFocus()
        searchVisible = false
        query = ""
    }
    val hasEntries = state is LoadState.Ready && state.value.isNotEmpty()
    BackHandler(enabled = searchVisible && hasEntries) { closeSearch() }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                modifier = Modifier.paperScrolledHeaderRule(scrollBehavior),
                title = { PaperAppBarTitle(stringResource(R.string.highlights_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        PaperIcon(PaperIconKey.BACK, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    if (hasEntries) {
                        PaperSearchToggle(
                            active = searchVisible,
                            contentDescription = stringResource(
                                if (searchVisible) R.string.highlights_search_close else R.string.highlights_search_open,
                            ),
                            onClick = { if (searchVisible) closeSearch() else searchVisible = true },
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
                title = stringResource(R.string.highlights_loading),
                loading = true,
                modifier = Modifier.fillMaxSize().padding(padding),
            )
            LoadState.Failed -> PaperStatePanel(
                title = stringResource(R.string.highlights_unavailable),
                body = stringResource(R.string.data_error_body),
                icon = PaperIconKey.ERROR,
                modifier = Modifier.fillMaxSize().padding(padding),
            )
            is LoadState.Ready -> if (state.value.isEmpty()) {
                PaperStatePanel(
                    title = stringResource(R.string.highlights_empty_title),
                    body = stringResource(R.string.highlights_empty_body),
                    modifier = Modifier.fillMaxSize().padding(padding),
                )
            } else {
                val entries = remember(state.value, query) { filterHighlightEntries(state.value, query) }
                Column(modifier = Modifier.fillMaxSize().padding(padding)) {
                    PaperSearchField(
                        visible = searchVisible,
                        query = query,
                        onQueryChange = { query = it },
                        label = stringResource(R.string.highlights_search_label),
                        clearDescription = stringResource(R.string.history_search_clear),
                    )
                    if (entries.isEmpty()) {
                        PaperStatePanel(
                            title = stringResource(R.string.highlights_search_empty_title),
                            icon = PaperIconKey.SEARCH,
                            actionLabel = stringResource(R.string.history_search_clear_action),
                            onAction = { query = "" },
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        HighlightList(entries, onOpenHighlight, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun HighlightList(
    entries: List<HighlightEntry>,
    onOpenHighlight: (HighlightEntry) -> Unit,
    modifier: Modifier,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(entries, key = HighlightEntry::annotationId) { entry ->
            HighlightCard(entry, onClick = { onOpenHighlight(entry) })
        }
    }
}

@Composable
private fun HighlightCard(entry: HighlightEntry, onClick: () -> Unit) {
    PaperSurface(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = entry.paperTitle,
            style = MaterialTheme.typography.labelLarge,
            color = PaperTheme.tokens.inkMuted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = entry.quote,
            style = MaterialTheme.typography.bodyMedium,
            color = PaperTheme.tokens.ink,
            maxLines = 6,
            overflow = TextOverflow.Ellipsis,
        )
        entry.note?.let { note ->
            Spacer(Modifier.height(6.dp))
            Text(
                text = note,
                style = MaterialTheme.typography.bodyMedium,
                color = PaperTheme.tokens.inkMuted,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

internal fun filterHighlightEntries(entries: List<HighlightEntry>, query: String): List<HighlightEntry> {
    val needle = query.trim()
    if (needle.isEmpty()) return entries
    return entries.filter { entry ->
        entry.paperTitle.contains(needle, ignoreCase = true) ||
            entry.quote.contains(needle, ignoreCase = true) ||
            entry.note?.contains(needle, ignoreCase = true) == true
    }
}
