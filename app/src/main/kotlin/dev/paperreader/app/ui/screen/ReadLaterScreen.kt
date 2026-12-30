package dev.paperreader.app.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.paperreader.app.R
import dev.paperreader.app.ui.components.PaperAppBarTitle
import dev.paperreader.app.ui.components.PaperStatePanel
import dev.paperreader.app.ui.components.PaperSurface
import dev.paperreader.app.ui.components.PaperTextButton
import dev.paperreader.app.ui.model.PaperUi
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.theme.PaperIcon
import dev.paperreader.app.ui.theme.PaperIconKey
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.logic.domain.repository.ReadLaterDirection

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReadLaterScreen(
    state: LoadState<List<PaperUi>>,
    onReadPaper: (PaperUi) -> Unit,
    onMove: (String, ReadLaterDirection) -> Unit,
    onRemove: (String) -> Unit,
    onBack: () -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                modifier = Modifier.paperScrolledHeaderRule(scrollBehavior),
                title = { PaperAppBarTitle(stringResource(R.string.read_later_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        PaperIcon(PaperIconKey.BACK, contentDescription = stringResource(R.string.back))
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
                title = stringResource(R.string.read_later_loading),
                loading = true,
                modifier = Modifier.fillMaxSize().padding(padding),
            )
            LoadState.Failed -> PaperStatePanel(
                title = stringResource(R.string.read_later_unavailable),
                body = stringResource(R.string.data_error_body),
                icon = PaperIconKey.ERROR,
                modifier = Modifier.fillMaxSize().padding(padding),
            )
            is LoadState.Ready -> if (state.value.isEmpty()) {
                PaperStatePanel(
                    title = stringResource(R.string.read_later_empty_title),
                    body = stringResource(R.string.read_later_empty_body),
                    modifier = Modifier.fillMaxSize().padding(padding),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 32.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(state.value, key = { _, paper -> paper.id }) { index, paper ->
                        ReadLaterRow(
                            paper = paper,
                            canMoveUp = index > 0,
                            canMoveDown = index < state.value.lastIndex,
                            onRead = { onReadPaper(paper) },
                            onMove = { direction -> onMove(paper.id, direction) },
                            onRemove = { onRemove(paper.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadLaterRow(
    paper: PaperUi,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onRead: () -> Unit,
    onMove: (ReadLaterDirection) -> Unit,
    onRemove: () -> Unit,
) {
    val moveUpLabel = stringResource(R.string.read_later_move_up_accessibility, paper.title)
    val moveDownLabel = stringResource(R.string.read_later_move_down_accessibility, paper.title)
    val removeLabel = stringResource(R.string.read_later_remove_accessibility, paper.title)
    PaperSurface {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClick = onRead),
        ) {
            Text(
                text = paper.title,
                style = MaterialTheme.typography.titleMedium,
                color = PaperTheme.tokens.ink,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (paper.authors.isNotEmpty()) {
                Text(
                    text = paper.authors.joinToString(", "),
                    style = MaterialTheme.typography.bodySmall,
                    color = PaperTheme.tokens.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            PaperTextButton(
                onClick = { onMove(ReadLaterDirection.UP) },
                enabled = canMoveUp,
                modifier = Modifier.semantics { contentDescription = moveUpLabel },
            ) {
                Text(stringResource(R.string.read_later_move_up), color = PaperTheme.tokens.ink)
            }
            PaperTextButton(
                onClick = { onMove(ReadLaterDirection.DOWN) },
                enabled = canMoveDown,
                modifier = Modifier.semantics { contentDescription = moveDownLabel },
            ) {
                Text(stringResource(R.string.read_later_move_down), color = PaperTheme.tokens.ink)
            }
            PaperTextButton(
                onClick = onRemove,
                modifier = Modifier.semantics { contentDescription = removeLabel },
            ) {
                Text(stringResource(R.string.remove), color = PaperTheme.tokens.danger)
            }
        }
    }
}
