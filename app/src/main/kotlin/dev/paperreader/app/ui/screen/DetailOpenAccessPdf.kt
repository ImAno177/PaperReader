package dev.paperreader.app.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.paperreader.app.R
import dev.paperreader.app.ui.components.PaperPrimaryButton
import dev.paperreader.app.ui.components.PaperSurface
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.logic.usecase.OpenAccessPdfFailure

@Composable
internal fun OpenAccessPdfCard(
    state: OpenAccessPdfUiState,
    canFind: Boolean,
    onFind: () -> Unit,
) {
    PaperSurface {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            state.messageRes()?.let { messageRes ->
                Text(
                    text = stringResource(messageRes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = PaperTheme.tokens.inkMuted,
                )
            }
            val showFind = canFind && state != OpenAccessPdfUiState.Searching && state != OpenAccessPdfUiState.Found
            if (state is OpenAccessPdfUiState.Failed || showFind) {
                PaperPrimaryButton(onClick = onFind) {
                    Text(
                        stringResource(
                            if (state is OpenAccessPdfUiState.Failed) R.string.retry else R.string.open_access_find_action,
                        ),
                    )
                }
            }
        }
    }
}

private fun OpenAccessPdfUiState.messageRes(): Int? = when (this) {
    OpenAccessPdfUiState.Idle -> null
    OpenAccessPdfUiState.Searching -> R.string.open_access_searching
    OpenAccessPdfUiState.Found -> R.string.open_access_found
    OpenAccessPdfUiState.NotFound -> R.string.open_access_not_found
    OpenAccessPdfUiState.NoSource -> R.string.open_access_no_source
    is OpenAccessPdfUiState.Failed -> when (failure) {
        OpenAccessPdfFailure.OFFLINE -> R.string.open_access_failed_offline
        OpenAccessPdfFailure.RATE_LIMITED -> R.string.open_access_failed_rate_limited
        OpenAccessPdfFailure.UNAVAILABLE -> R.string.open_access_failed_unavailable
        OpenAccessPdfFailure.INVALID -> R.string.open_access_failed_invalid
    }
}
