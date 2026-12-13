package dev.paperreader.app.ui.state

import androidx.compose.runtime.Immutable

@Immutable
data class DownloadActionUiState(
    val requestingManifestations: Set<String> = emptySet(),
    val failedManifestations: Set<String> = emptySet(),
    val actingTaskIds: Set<String> = emptySet(),
    val failedTaskIds: Set<String> = emptySet(),
)
