package dev.paperreader.app.ui.screen

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.paperreader.app.R
import dev.paperreader.app.ui.components.PaperLabel
import dev.paperreader.app.ui.components.PaperMetaRow
import dev.paperreader.app.ui.components.PaperProgress
import dev.paperreader.app.ui.components.PaperSurface
import dev.paperreader.app.ui.components.StatusBadge
import dev.paperreader.app.ui.components.paperAuthorSummary
import dev.paperreader.app.ui.model.PaperUi
import dev.paperreader.app.ui.model.displayProviderName
import dev.paperreader.app.ui.model.displayValue
import dev.paperreader.app.ui.theme.PaperIcon
import dev.paperreader.app.ui.theme.PaperIconKey
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.logic.domain.ReadingStatus

@Composable
internal fun LibraryListPaperCard(
    paper: PaperUi,
    onOpen: () -> Unit,
    onRead: () -> Unit,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    PaperSurface(
        contentPadding = PaddingValues(0.dp),
        containerColor = if (selected) PaperTheme.tokens.primaryContainer else PaperTheme.tokens.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .openForReading(onRead = onRead, onSelect = onSelect)
                .padding(start = 16.dp, top = 4.dp, end = 4.dp, bottom = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PaperMetaRow(
                    source = paper.sources.singleOrNull()?.displayProviderName()
                        ?: paper.sources.joinToString { it.displayProviderName() },
                    year = (paper.publishedDate?.year ?: paper.publicationYear)?.toString(),
                    identifier = paper.primaryIdentifier?.displayValue(),
                    modifier = Modifier.weight(1f),
                )
                LibraryInfoButton(onOpen)
            }
            Column(Modifier.padding(end = 12.dp)) {
                Text(
                    text = paper.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = PaperTheme.tokens.ink,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = paperAuthorSummary(paper.authors),
                    modifier = Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = PaperTheme.tokens.inkMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (paper.progress > 0f) {
                    PaperProgress(paper.progress, modifier = Modifier.padding(top = 12.dp), showPercentage = true)
                }
                val showStatus = paper.showsStatusBadge()
                if (showStatus || paper.annotationCount > 0) {
                    Row(modifier = Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (showStatus) LibraryStatusBadge(paper)
                        if (paper.annotationCount > 0) LibraryAnnotationBadge(paper.annotationCount)
                    }
                }
            }
        }
    }
}

private fun PaperUi.showsStatusBadge(): Boolean =
    status == ReadingStatus.FINISHED || (status == ReadingStatus.READING && progress <= 0f)

@Composable
internal fun LibraryGridPaperCard(
    paper: PaperUi,
    onOpen: () -> Unit,
    onRead: () -> Unit,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    PaperSurface(
        contentPadding = PaddingValues(0.dp),
        containerColor = if (selected) PaperTheme.tokens.primaryContainer else PaperTheme.tokens.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .openForReading(onRead = onRead, onSelect = onSelect)
                .padding(start = 14.dp, top = 14.dp, end = 4.dp, bottom = 4.dp),
        ) {
            PaperMetaRow(
                source = paper.sources.firstOrNull()?.displayProviderName(),
                year = (paper.publishedDate?.year ?: paper.publicationYear)?.toString(),
                identifier = null,
            )
            Text(
                text = paper.title,
                modifier = Modifier.padding(top = 8.dp, end = 10.dp).semantics { contentDescription = paper.title },
                style = MaterialTheme.typography.titleMedium,
                color = PaperTheme.tokens.ink,
            )
            if (paper.progress > 0f) {
                PaperProgress(paper.progress, modifier = Modifier.padding(top = 10.dp, end = 10.dp))
            }
            if (paper.showsStatusBadge() || paper.annotationCount > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LibraryGridStateBadge(paper, Modifier.weight(1f, fill = false))
                    LibraryInfoButton(onOpen)
                }
            } else {
                LibraryInfoButton(onOpen, Modifier.align(Alignment.End))
            }
        }
    }
}

@Composable
internal fun ContinueReadingCard(paper: PaperUi, onRead: () -> Unit) {
    PaperSurface(contentPadding = PaddingValues(0.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    role = Role.Button,
                    onClickLabel = stringResource(R.string.library_continue_reading),
                    onClick = onRead,
                )
                .padding(horizontal = 16.dp, vertical = 16.dp),
        ) {
            PaperLabel(stringResource(R.string.library_continue_reading), color = PaperTheme.tokens.secondary)
            Text(
                text = paper.title,
                modifier = Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.titleLarge,
                fontFamily = PaperTheme.tokens.titleFont,
                color = PaperTheme.tokens.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            PaperProgress(paper.progress, modifier = Modifier.padding(top = 12.dp), showPercentage = true)
        }
    }
}

@Composable
private fun LibraryGridStateBadge(paper: PaperUi, modifier: Modifier) {
    if (!paper.showsStatusBadge()) {
        LibraryAnnotationBadge(paper.annotationCount, modifier)
        return
    }
    val status = libraryReadingStatusLabel(paper.status)
    val description = if (paper.annotationCount > 0) {
        stringResource(
            R.string.library_grid_state_description,
            status,
            pluralStringResource(R.plurals.paper_highlight_count, paper.annotationCount, paper.annotationCount),
        )
    } else {
        status
    }
    StatusBadge(
        text = if (paper.annotationCount > 0) {
            stringResource(R.string.library_grid_state_count, status, paper.annotationCount)
        } else {
            status
        },
        color = when (paper.status) {
            ReadingStatus.UNREAD -> PaperTheme.tokens.secondary
            ReadingStatus.READING -> PaperTheme.tokens.primary
            ReadingStatus.FINISHED -> PaperTheme.tokens.success
        },
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
    )
}

@Composable
private fun LibraryStatusBadge(paper: PaperUi) {
    StatusBadge(
        text = libraryReadingStatusLabel(paper.status),
        icon = if (paper.status == ReadingStatus.FINISHED) PaperIconKey.DONE else null,
        color = if (paper.status == ReadingStatus.FINISHED) {
            PaperTheme.tokens.success
        } else {
            PaperTheme.tokens.primary
        },
    )
}

@Composable
private fun LibraryAnnotationBadge(count: Int, modifier: Modifier = Modifier) {
    StatusBadge(
        text = pluralStringResource(R.plurals.paper_highlight_count, count, count),
        color = PaperTheme.tokens.secondary,
        modifier = modifier,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.openForReading(onRead: () -> Unit, onSelect: () -> Unit): Modifier = combinedClickable(
    role = Role.Button,
    onClickLabel = stringResource(R.string.library_read_paper),
    onLongClickLabel = stringResource(R.string.library_select_paper),
    onLongClick = onSelect,
    onClick = onRead,
)

@Composable
private fun LibraryInfoButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier.size(48.dp)) {
        PaperIcon(
            PaperIconKey.INFO,
            contentDescription = stringResource(R.string.paper_detail_title),
            tint = PaperTheme.tokens.inkMuted,
        )
    }
}

@Composable
private fun libraryReadingStatusLabel(status: ReadingStatus): String = stringResource(
    when (status) {
        ReadingStatus.UNREAD -> R.string.status_unread
        ReadingStatus.READING -> R.string.status_reading
        ReadingStatus.FINISHED -> R.string.status_finished
    },
)
