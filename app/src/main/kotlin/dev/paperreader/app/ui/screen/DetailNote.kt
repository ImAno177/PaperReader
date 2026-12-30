package dev.paperreader.app.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.paperreader.app.R
import dev.paperreader.app.ui.components.PaperSectionHeader
import dev.paperreader.app.ui.components.PaperSurface
import dev.paperreader.app.ui.components.PaperTextButton
import dev.paperreader.app.ui.components.paperTextFieldColors
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.logic.domain.MAX_PAPER_NOTE_LENGTH
import dev.paperreader.logic.domain.paperNoteLength
import dev.paperreader.logic.domain.repository.SetPaperNoteResult
import kotlinx.coroutines.launch
import java.util.concurrent.CancellationException

@Composable
internal fun PaperDetailNote(
    note: String?,
    onEdit: () -> Unit,
) {
    PaperSurface {
        PaperSectionHeader(
            title = stringResource(R.string.paper_note_title),
            action = {
                PaperTextButton(onClick = onEdit) {
                    Text(
                        stringResource(if (note == null) R.string.paper_note_add else R.string.paper_note_edit),
                        color = PaperTheme.tokens.ink,
                    )
                }
            },
        )
        if (note != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = note,
                style = MaterialTheme.typography.bodyMedium,
                color = PaperTheme.tokens.ink,
            )
        }
    }
}

@Composable
internal fun PaperDetailReadLater(
    queued: Boolean,
    onToggle: () -> Unit,
) {
    PaperSurface {
        PaperSectionHeader(
            title = stringResource(R.string.read_later_title),
            action = {
                PaperTextButton(onClick = onToggle) {
                    Text(
                        stringResource(if (queued) R.string.read_later_remove else R.string.read_later_add),
                        color = PaperTheme.tokens.ink,
                    )
                }
            },
        )
        if (queued) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.read_later_queued),
                style = MaterialTheme.typography.bodyMedium,
                color = PaperTheme.tokens.inkMuted,
            )
        }
    }
}

@Composable
internal fun PaperNoteEditorDialog(
    note: String?,
    onDismiss: () -> Unit,
    onSave: suspend (String) -> SetPaperNoteResult,
) {
    var text by rememberSaveable { mutableStateOf(note.orEmpty()) }
    var errorRes by rememberSaveable { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val length = paperNoteLength(text.trim())

    fun save() {
        if (busy) return
        scope.launch {
            busy = true
            errorRes = null
            try {
                when (onSave(text)) {
                    is SetPaperNoteResult.Saved,
                    is SetPaperNoteResult.Cleared,
                    -> onDismiss()
                    SetPaperNoteResult.TooLong -> errorRes = R.string.paper_note_too_long
                    SetPaperNoteResult.PaperNotFound -> errorRes = R.string.paper_note_save_failed
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                errorRes = R.string.paper_note_save_failed
            } finally {
                busy = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.paper_note_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    colors = paperTextFieldColors(),
                    value = text,
                    onValueChange = { text = it; errorRes = null },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                    minLines = 4,
                    label = { Text(stringResource(R.string.paper_note_field)) },
                    supportingText = {
                        Text(stringResource(R.string.paper_note_limit, length, MAX_PAPER_NOTE_LENGTH))
                    },
                )
                errorRes?.let { Text(stringResource(it), color = PaperTheme.tokens.danger) }
            }
        },
        dismissButton = {
            PaperTextButton(onClick = onDismiss, enabled = !busy) {
                Text(stringResource(R.string.cancel))
            }
        },
        confirmButton = {
            PaperTextButton(enabled = !busy, onClick = ::save) {
                Text(stringResource(R.string.save))
            }
        },
    )
}
