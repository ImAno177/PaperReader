package dev.paperreader.app.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.paperreader.app.R
import dev.paperreader.app.ui.components.PaperProgress
import dev.paperreader.app.ui.components.PaperSegmentOption
import dev.paperreader.app.ui.components.PaperSegmentedControl
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.logic.domain.ReadingStatus

@Composable
internal fun ReadingStatusSection(
    status: ReadingStatus,
    progress: Float,
    onStatusChange: (ReadingStatus) -> Unit,
) {
    val options = ReadingStatus.entries.map { option ->
        PaperSegmentOption(value = option, label = readingStatusLabel(option))
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.reading_status_title),
            style = MaterialTheme.typography.labelLarge,
            color = PaperTheme.tokens.inkMuted,
        )
        PaperSegmentedControl(
            options = options,
            selected = status,
            onSelect = onStatusChange,
        )
        if (progress > 0f) {
            Spacer(Modifier.height(2.dp))
            PaperProgress(
                progress = progress,
                label = stringResource(R.string.reading_progress_label),
            )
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
