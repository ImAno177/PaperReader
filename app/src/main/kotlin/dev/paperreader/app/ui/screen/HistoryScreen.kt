package dev.paperreader.app.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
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
import dev.paperreader.app.ui.model.PaperDateFormat
import dev.paperreader.app.ui.model.ReadingHistoryUi
import dev.paperreader.app.ui.model.toEnglishDisplayDateTime
import dev.paperreader.app.ui.model.toEnglishRelativeTime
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
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 32.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(
                        items = state.value,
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
                        entry.lastReadAt.toEnglishRelativeTime()
                    } else {
                        entry.lastReadAt.toEnglishDisplayDateTime(dateFormat)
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
