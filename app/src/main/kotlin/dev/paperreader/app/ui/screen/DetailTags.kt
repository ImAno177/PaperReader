package dev.paperreader.app.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.paperreader.app.R
import dev.paperreader.app.ui.components.PaperFilterChip
import dev.paperreader.app.ui.components.PaperSectionHeader
import dev.paperreader.app.ui.components.PaperSurface
import dev.paperreader.app.ui.components.PaperTextButton
import dev.paperreader.app.ui.components.paperTextFieldColors
import dev.paperreader.app.ui.model.PaperTagUi
import dev.paperreader.app.ui.model.TagSummaryUi
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.logic.domain.repository.AddPaperTagResult
import dev.paperreader.logic.domain.repository.RemovePaperTagResult
import java.util.concurrent.CancellationException
import kotlinx.coroutines.launch

private const val MAX_TAG_SUGGESTIONS = 12

@Composable
internal fun PaperDetailTags(
    tags: List<PaperTagUi>,
    onEdit: () -> Unit,
) {
    PaperSurface {
        PaperSectionHeader(
            title = stringResource(R.string.paper_tags_title),
            action = {
                PaperTextButton(onClick = onEdit) {
                    Text(stringResource(R.string.paper_tags_edit), color = PaperTheme.tokens.ink)
                }
            },
        )
        if (tags.isEmpty()) {
            Text(
                text = stringResource(R.string.paper_tags_empty),
                style = MaterialTheme.typography.bodySmall,
                color = PaperTheme.tokens.inkMuted,
            )
        } else {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                tags.forEach { tag ->
                    PaperFilterChip(
                        text = tag.name,
                        selected = false,
                        onClick = onEdit,
                        role = Role.Button,
                    )
                }
            }
        }
    }
}

@Composable
internal fun PaperTagEditorDialog(
    paperTags: List<PaperTagUi>,
    allTags: LoadState<List<TagSummaryUi>>,
    onDismiss: () -> Unit,
    onAdd: suspend (String) -> AddPaperTagResult,
    onRemove: suspend (Long) -> RemovePaperTagResult,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var errorRes by rememberSaveable { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val attachedIds = paperTags.mapTo(hashSetOf()) { it.id }
    val typed = name.trim()
    val suggestions = (allTags as? LoadState.Ready)?.value.orEmpty()
        .filter { it.id !in attachedIds && (typed.isEmpty() || it.name.contains(typed, ignoreCase = true)) }
        .take(MAX_TAG_SUGGESTIONS)

    fun runChange(change: suspend () -> Unit) {
        if (busy) return
        scope.launch {
            busy = true
            errorRes = null
            try {
                change()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                errorRes = R.string.tag_save_failed
            } finally {
                busy = false
            }
        }
    }

    fun submit(text: String) {
        runChange {
            when (onAdd(text)) {
                is AddPaperTagResult.Added,
                is AddPaperTagResult.AlreadyAttached,
                -> {
                    name = ""
                    focusManager.clearFocus()
                }
                AddPaperTagResult.InvalidName -> errorRes = R.string.tag_name_invalid
                AddPaperTagResult.LimitReached -> errorRes = R.string.tag_limit_reached
                AddPaperTagResult.PaperNotFound -> errorRes = R.string.tag_save_failed
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.paper_tags_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (paperTags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        paperTags.forEach { tag ->
                            PaperFilterChip(
                                text = tag.name,
                                selected = true,
                                onClick = { runChange { onRemove(tag.id) } },
                                role = Role.Checkbox,
                            )
                        }
                    }
                }
                OutlinedTextField(
                    colors = paperTextFieldColors(),
                    value = name,
                    onValueChange = { name = it; errorRes = null },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                    singleLine = true,
                    label = { Text(stringResource(R.string.tag_name)) },
                    supportingText = { Text(stringResource(R.string.tag_name_limit, typed.length)) },
                    keyboardActions = KeyboardActions(onDone = { if (typed.isNotEmpty()) submit(typed) }),
                )
                if (suggestions.isNotEmpty()) {
                    PaperSectionHeader(title = stringResource(R.string.paper_tags_suggestions))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        suggestions.forEach { tag ->
                            PaperFilterChip(
                                text = tag.name,
                                selected = false,
                                onClick = { submit(tag.name) },
                                role = Role.Button,
                            )
                        }
                    }
                }
                errorRes?.let { Text(stringResource(it), color = PaperTheme.tokens.danger) }
            }
        },
        dismissButton = {
            PaperTextButton(onClick = onDismiss, enabled = !busy) {
                Text(stringResource(R.string.cancel))
            }
        },
        confirmButton = {
            PaperTextButton(enabled = !busy && typed.isNotEmpty(), onClick = { submit(typed) }) {
                Text(stringResource(R.string.tag_add))
            }
        },
    )
}
