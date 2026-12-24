package dev.paperreader.app.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.paperreader.app.R
import dev.paperreader.app.ui.components.PaperAppBarTitle
import dev.paperreader.app.ui.components.PaperLabel
import dev.paperreader.app.ui.components.PaperProgress
import dev.paperreader.app.ui.components.PaperStatePanel
import dev.paperreader.app.ui.components.PaperSurface
import dev.paperreader.app.ui.components.PaperTextButton
import dev.paperreader.app.ui.components.paperTextFieldColors
import dev.paperreader.app.ui.model.appLocale
import dev.paperreader.app.ui.model.PaperDateFormat
import dev.paperreader.app.ui.model.ReadingHistoryUi
import dev.paperreader.app.ui.model.toDisplayDateTime
import dev.paperreader.app.ui.model.toRelativeDisplayTime
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.theme.PaperIcon
import dev.paperreader.app.ui.theme.PaperIconKey
import dev.paperreader.app.ui.theme.PaperTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    state: LoadState<List<ReadingHistoryUi>>,
    onOpenPaper: (String) -> Unit,
    onRemove: (String) -> Unit,
    dateFormat: PaperDateFormat = PaperDateFormat.DEFAULT,
    relativeTimeEnabled: Boolean = false,
) {
    var pendingRemovalId by rememberSaveable { mutableStateOf<String?>(null) }
    var searchVisible by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    fun closeSearch() {
        focusManager.clearFocus()
        searchVisible = false
        query = ""
    }
    val historyEmpty = state is LoadState.Ready && state.value.isEmpty()
    LaunchedEffect(historyEmpty) {
        if (historyEmpty) {
            searchVisible = false
            query = ""
        }
    }
    val searchShown = searchVisible && state is LoadState.Ready && state.value.isNotEmpty()
    BackHandler(enabled = searchShown) { closeSearch() }
    val pendingRemoval = remember(state, pendingRemovalId) {
        (state as? LoadState.Ready)
            ?.value
            ?.firstOrNull { it.workId == pendingRemovalId }
    }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                modifier = Modifier.paperScrolledHeaderRule(scrollBehavior),
                title = { PaperAppBarTitle(stringResource(R.string.history_title)) },
                actions = {
                    if (state is LoadState.Ready && state.value.isNotEmpty()) {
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
                                        if (searchVisible) PaperTheme.tokens.primaryContainer else Color.Transparent,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                PaperIcon(
                                    PaperIconKey.SEARCH,
                                    contentDescription = stringResource(
                                        if (searchVisible) R.string.history_search_close else R.string.history_search_open,
                                    ),
                                    tint = if (searchVisible) {
                                        PaperTheme.tokens.onPrimaryContainer
                                    } else {
                                        PaperTheme.tokens.ink
                                    },
                                )
                            }
                        }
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
                title = stringResource(R.string.history_loading_title),
                loading = true,
                modifier = Modifier.fillMaxSize().padding(padding),
            )

            LoadState.Failed -> PaperStatePanel(
                title = stringResource(R.string.data_error_title),
                body = stringResource(R.string.data_error_body),
                icon = PaperIconKey.ERROR,
                modifier = Modifier.fillMaxSize().padding(padding),
            )

            is LoadState.Ready -> if (state.value.isEmpty()) {
                PaperStatePanel(
                    title = stringResource(R.string.history_empty_title),
                    body = stringResource(R.string.history_empty_body),
                    icon = PaperIconKey.HISTORY,
                    modifier = Modifier.fillMaxSize().padding(padding),
                )
            } else {
                val entries = remember(state.value, query) { filterHistoryEntries(state.value, query) }
                Column(modifier = Modifier.fillMaxSize().padding(padding)) {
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
                            onValueChange = { query = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, top = 12.dp, end = 16.dp)
                                .focusRequester(focusRequester),
                            singleLine = true,
                            label = { Text(stringResource(R.string.history_search_label)) },
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.None,
                                autoCorrectEnabled = false,
                                imeAction = ImeAction.Done,
                            ),
                            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                            leadingIcon = { PaperIcon(PaperIconKey.SEARCH, contentDescription = null) },
                            trailingIcon = {
                                if (query.isNotEmpty()) {
                                    IconButton(onClick = { query = "" }, modifier = Modifier.size(48.dp)) {
                                        PaperIcon(
                                            PaperIconKey.CLOSE,
                                            contentDescription = stringResource(R.string.history_search_clear),
                                        )
                                    }
                                }
                            },
                        )
                    }
                    if (entries.isEmpty()) {
                        PaperStatePanel(
                            title = stringResource(R.string.history_search_empty_title),
                            icon = PaperIconKey.SEARCH,
                            actionLabel = stringResource(R.string.history_search_clear_action),
                            onAction = { query = "" },
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 32.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(
                                items = entries,
                                key = ReadingHistoryUi::workId,
                                contentType = { "history-row" },
                            ) { entry ->
                                HistoryRow(
                                    entry = entry,
                                    onOpenPaper = onOpenPaper,
                                    onRemove = { pendingRemovalId = it },
                                    dateFormat = dateFormat,
                                    relativeTimeEnabled = relativeTimeEnabled,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    pendingRemoval?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingRemovalId = null },
            title = { Text(stringResource(R.string.remove_history_title)) },
            text = { Text(stringResource(R.string.remove_history_body, entry.title)) },
            confirmButton = {
                PaperTextButton(
                    onClick = {
                        pendingRemovalId = null
                        onRemove(entry.workId)
                    },
                ) { Text(stringResource(R.string.remove_history_confirm), color = PaperTheme.tokens.danger) }
            },
            dismissButton = {
                PaperTextButton(onClick = { pendingRemovalId = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

internal fun filterHistoryEntries(entries: List<ReadingHistoryUi>, query: String): List<ReadingHistoryUi> {
    val needle = query.trim()
    if (needle.isEmpty()) return entries
    return entries.filter { it.title.contains(needle, ignoreCase = true) }
}

@Composable
private fun HistoryRow(
    entry: ReadingHistoryUi,
    onOpenPaper: (String) -> Unit,
    onRemove: (String) -> Unit,
    dateFormat: PaperDateFormat,
    relativeTimeEnabled: Boolean,
) {
    PaperSurface(contentPadding = PaddingValues(start = 16.dp, top = 14.dp, end = 4.dp, bottom = 14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClick = { onOpenPaper(entry.workId) }),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(entry.title, style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(
                    text = if (relativeTimeEnabled) {
                        entry.lastReadAt.toRelativeDisplayTime(LocalResources.current)
                    } else {
                        entry.lastReadAt.toDisplayDateTime(dateFormat, appLocale())
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = PaperTheme.tokens.inkMuted,
                )
                val sessionCountText = pluralStringResource(
                    R.plurals.reading_session_count,
                    entry.sessionCount,
                    entry.sessionCount,
                )
                val minutesText = stringResource(R.string.reading_minutes, entry.totalReadDuration.toMinutes())
                PaperLabel("$sessionCountText · $minutesText")
                if (entry.progression > 0f) {
                    Spacer(Modifier.height(6.dp))
                    PaperProgress(entry.progression, showPercentage = true)
                }
            }
            IconButton(onClick = { onRemove(entry.workId) }, modifier = Modifier.size(48.dp)) {
                PaperIcon(
                    PaperIconKey.DELETE,
                    contentDescription = stringResource(R.string.remove_history_accessibility, entry.title),
                )
            }
        }
    }
}
