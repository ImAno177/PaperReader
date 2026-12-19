package dev.paperreader.app.ui.screen

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.paperreader.app.R
import dev.paperreader.app.reader.PdfReaderActivity
import dev.paperreader.app.reader.ReadablePaperActivity
import dev.paperreader.app.ui.components.PaperTextButton
import dev.paperreader.app.ui.model.PaperCollectionUi
import dev.paperreader.app.ui.model.PaperUi
import dev.paperreader.app.ui.model.citationText
import dev.paperreader.app.ui.model.displayValue
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.theme.PaperIcon
import dev.paperreader.app.ui.theme.PaperIconKey
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.app.ui.theme.PaperThemeMode
import dev.paperreader.app.ui.theme.PaperThemePreset
import dev.paperreader.logic.domain.ManifestationId
import dev.paperreader.logic.domain.ManifestationType
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.domain.repository.SetPaperCollectionsResult
import dev.paperreader.logic.task.DownloadedPaper
import java.util.concurrent.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun PaperActionsMenu(
    paper: PaperUi,
    onManageCollections: () -> Unit,
    onRequestRemove: () -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    IconButton(onClick = { expanded = true }, modifier = Modifier.size(48.dp)) {
        PaperIcon(PaperIconKey.MORE_VERTICAL, contentDescription = stringResource(R.string.more_actions))
    }
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.copy_citation)) },
            leadingIcon = { PaperIcon(PaperIconKey.COPY, contentDescription = null) },
            onClick = {
                expanded = false
                clipboard?.setPrimaryClip(ClipData.newPlainText(paper.title, paper.citationText()))
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.share_citation)) },
            leadingIcon = { PaperIcon(PaperIconKey.OPEN_EXTERNAL, contentDescription = null) },
            onClick = {
                expanded = false
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, paper.citationText())
                }
                context.startActivity(Intent.createChooser(send, null))
            },
        )
        paper.primaryIdentifier?.let { identifier ->
            DropdownMenuItem(
                text = { Text(stringResource(R.string.copy_identifier)) },
                leadingIcon = { PaperIcon(PaperIconKey.COPY, contentDescription = null) },
                onClick = {
                    clipboard?.setPrimaryClip(
                        ClipData.newPlainText(
                            paper.title,
                            identifier.displayValue(),
                        ),
                    )
                    expanded = false
                },
            )
        }
        DropdownMenuItem(
            text = { Text(stringResource(R.string.manage_collections)) },
            leadingIcon = { PaperIcon(PaperIconKey.FOLDER, contentDescription = null) },
            onClick = {
                expanded = false
                onManageCollections()
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.remove_paper), color = PaperTheme.tokens.danger) },
            leadingIcon = {
                PaperIcon(PaperIconKey.DELETE, contentDescription = null, tint = PaperTheme.tokens.danger)
            },
            onClick = {
                expanded = false
                onRequestRemove()
            },
        )
    }
}

@Composable
internal fun CollectionAssignmentDialog(
    paper: PaperUi,
    collections: LoadState<List<PaperCollectionUi>>,
    onDismiss: () -> Unit,
    onSave: suspend (Set<Long>) -> SetPaperCollectionsResult,
) {
    val available = (collections as? LoadState.Ready)?.value.orEmpty()
    var selectedIds by rememberSaveable(
        paper.id,
        stateSaver = listSaver(
            save = { ids -> ids.sorted() },
            restore = { ids -> ids.toSet() },
        ),
    ) { mutableStateOf(paper.collectionIds) }
    var saving by remember { mutableStateOf(false) }
    var errorRes by rememberSaveable { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(collections) {
        if (collections is LoadState.Ready) {
            selectedIds = selectedIds.intersect(available.mapTo(mutableSetOf(), PaperCollectionUi::id))
        }
    }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(R.string.paper_collections_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (collections) {
                    LoadState.Loading -> Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = PaperTheme.tokens.ink,
                            strokeWidth = 2.dp,
                        )
                        Text(stringResource(R.string.collections_loading))
                    }

                    LoadState.Failed -> Text(
                        stringResource(R.string.paper_collections_load_failed),
                        color = PaperTheme.tokens.danger,
                    )

                    is LoadState.Ready -> if (available.isEmpty()) {
                        Text(
                            stringResource(R.string.paper_collections_empty),
                            color = PaperTheme.tokens.inkMuted,
                        )
                    } else {
                        Column(
                            modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                        ) {
                            available.forEach { collection ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .selectable(
                                            selected = collection.id in selectedIds,
                                            role = Role.Checkbox,
                                            onClick = {
                                                selectedIds = if (collection.id in selectedIds) {
                                                    selectedIds - collection.id
                                                } else {
                                                    selectedIds + collection.id
                                                }
                                            },
                                        ),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Checkbox(
                                        checked = collection.id in selectedIds,
                                        onCheckedChange = null,
                                    )
                                    Text(collection.name, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
                errorRes?.let { value ->
                    Text(stringResource(value), color = PaperTheme.tokens.danger)
                }
            }
        },
        dismissButton = {
            PaperTextButton(onClick = onDismiss, enabled = !saving) {
                Text(stringResource(R.string.cancel))
            }
        },
        confirmButton = {
            PaperTextButton(
                enabled = collections is LoadState.Ready && available.isNotEmpty() && !saving,
                onClick = {
                    scope.launch {
                        saving = true
                        errorRes = null
                        try {
                            when (onSave(selectedIds)) {
                                SetPaperCollectionsResult.Updated -> onDismiss()
                                SetPaperCollectionsResult.PaperNotFound,
                                is SetPaperCollectionsResult.CollectionNotFound,
                                -> errorRes = R.string.paper_collections_save_failed
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            errorRes = R.string.paper_collections_save_failed
                        } finally {
                            saving = false
                        }
                    }
                },
            ) {
                if (saving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = PaperTheme.tokens.ink,
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.size(8.dp))
                }
                Text(stringResource(R.string.save))
            }
        },
    )
}

@Composable
internal fun ManifestationDeleteDialog(
    isImportedLocalPdf: Boolean,
    deleting: Boolean,
    onDismiss: () -> Unit,
    onConfirmDelete: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!deleting) onDismiss() },
        title = { Text(stringResource(R.string.delete_local_copy_title)) },
        text = {
            Text(
                stringResource(
                    if (isImportedLocalPdf) R.string.delete_imported_local_copy_body
                    else R.string.delete_local_copy_body,
                ),
            )
        },
        dismissButton = {
            PaperTextButton(onClick = onDismiss, enabled = !deleting) {
                Text(stringResource(R.string.cancel))
            }
        },
        confirmButton = {
            PaperTextButton(enabled = !deleting, onClick = onConfirmDelete) {
                if (deleting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = PaperTheme.tokens.ink,
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.size(8.dp))
                }
                Text(stringResource(R.string.delete), color = PaperTheme.tokens.danger)
            }
        },
    )
}

internal fun openDownloadedPdf(
    context: Context,
    downloadedPaper: DownloadedPaper,
    workId: String,
    paperTitle: String,
    themePreset: PaperThemePreset,
    themeKey: String,
    themeMode: PaperThemeMode,
) {
    context.startActivity(
        PdfReaderActivity.createIntent(
            context = context,
            downloadedPaper = downloadedPaper,
            workId = WorkId(workId),
            title = paperTitle,
            themePreset = themePreset,
            themeKey = themeKey,
            themeMode = themeMode,
        ),
    )
}

internal fun openReadablePaper(
    context: Context,
    workId: String,
    manifestationId: String,
    paperTitle: String,
    themePreset: PaperThemePreset,
    themeKey: String,
    themeMode: PaperThemeMode,
    showImagesInDescription: Boolean,
) {
    context.startActivity(
        ReadablePaperActivity.createIntent(
            context = context,
            workId = WorkId(workId),
            manifestationId = ManifestationId(manifestationId),
            title = paperTitle,
            themePreset = themePreset,
            themeKey = themeKey,
            themeMode = themeMode,
            showImagesInDescription = showImagesInDescription,
        ),
    )
}

@Composable
internal fun downloadFailureMessage(failureCode: String?): String = when {
    failureCode == "PDF_TOO_LARGE" -> stringResource(R.string.download_failed_too_large)
    failureCode == "INVALID_PDF" -> stringResource(R.string.download_failed_invalid_pdf)
    failureCode == "PDF_UNAVAILABLE" -> stringResource(R.string.download_failed_unavailable)
    failureCode == "HTTP_401" -> stringResource(R.string.download_failed_auth_required)
    failureCode == "HTTP_403" -> stringResource(R.string.download_failed_forbidden)
    failureCode in setOf("HTTP_404", "HTTP_410") -> stringResource(R.string.download_failed_missing)
    failureCode?.endsWith("_RETRY_EXHAUSTED") == true -> stringResource(R.string.download_failed_retry_exhausted)
    failureCode?.startsWith("HTTP_") == true -> stringResource(
        R.string.download_failed_http,
        failureCode.removePrefix("HTTP_"),
    )
    else -> stringResource(R.string.download_failed_generic)
}

@Composable
internal fun manifestationTypeLabel(type: ManifestationType): String = stringResource(
    when (type) {
        ManifestationType.PREPRINT -> R.string.manifestation_preprint
        ManifestationType.ACCEPTED_MANUSCRIPT -> R.string.manifestation_accepted
        ManifestationType.VERSION_OF_RECORD -> R.string.manifestation_record
        ManifestationType.OTHER -> R.string.manifestation_other
    },
)
