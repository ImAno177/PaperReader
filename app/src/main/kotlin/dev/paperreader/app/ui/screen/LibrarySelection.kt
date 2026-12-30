package dev.paperreader.app.ui.screen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.paperreader.app.R
import dev.paperreader.app.ui.components.PaperTextButton
import dev.paperreader.app.ui.components.paperTextFieldColors
import dev.paperreader.app.ui.model.PaperCollectionUi
import dev.paperreader.app.ui.theme.PaperIcon
import dev.paperreader.app.ui.theme.PaperIconKey
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.logic.domain.ReadingStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibrarySelectionTopBar(
    count: Int,
    onAddToCollection: () -> Unit,
    onAddTags: () -> Unit,
    onSetStatus: () -> Unit,
    onRemove: () -> Unit,
    onClose: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    TopAppBar(
        navigationIcon = {
            IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                PaperIcon(PaperIconKey.CLOSE, contentDescription = stringResource(R.string.library_selection_clear))
            }
        },
        title = { Text(pluralStringResource(R.plurals.library_selected_count, count, count)) },
        actions = {
            IconButton(onClick = onAddToCollection, modifier = Modifier.size(48.dp)) {
                PaperIcon(PaperIconKey.FOLDER, contentDescription = stringResource(R.string.library_add_to_collection))
            }
            Box {
                IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(48.dp)) {
                    PaperIcon(
                        PaperIconKey.MORE_VERTICAL,
                        contentDescription = stringResource(R.string.library_selection_more),
                    )
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.library_selection_add_tags)) },
                        onClick = {
                            menuExpanded = false
                            onAddTags()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.library_selection_set_status)) },
                        onClick = {
                            menuExpanded = false
                            onSetStatus()
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(R.string.library_selection_remove),
                                color = PaperTheme.tokens.danger,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onRemove()
                        },
                    )
                }
            }
        },
        colors = topBarColors(),
    )
}

@Composable
internal fun AddToCollectionDialog(
    collections: List<PaperCollectionUi>,
    onPick: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.library_add_to_collection)) },
        text = {
            Column {
                if (collections.isEmpty()) Text(stringResource(R.string.collections_empty_title))
                collections.forEach { collection ->
                    PaperTextButton(
                        onClick = { onPick(collection.id) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) { Text(collection.name) }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            PaperTextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
internal fun RemoveSelectedDialog(count: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(pluralStringResource(R.plurals.library_remove_selected_title, count, count)) },
        text = { Text(stringResource(R.string.remove_paper_body)) },
        confirmButton = {
            PaperTextButton(onClick = onConfirm) {
                Text(stringResource(R.string.remove_paper_confirm), color = PaperTheme.tokens.danger)
            }
        },
        dismissButton = {
            PaperTextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
internal fun AddTagsDialog(count: Int, onAdd: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    val typed = name.trim()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(pluralStringResource(R.plurals.library_add_tags_title, count, count)) },
        text = {
            OutlinedTextField(
                colors = paperTextFieldColors(),
                value = name,
                onValueChange = { name = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(stringResource(R.string.tag_name)) },
                supportingText = { Text(stringResource(R.string.tag_name_limit, typed.length)) },
            )
        },
        confirmButton = {
            PaperTextButton(enabled = typed.isNotEmpty(), onClick = { onAdd(typed) }) {
                Text(stringResource(R.string.tag_add))
            }
        },
        dismissButton = {
            PaperTextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
internal fun SetStatusDialog(onPick: (ReadingStatus) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.reading_status_title)) },
        text = {
            Column {
                ReadingStatus.entries.forEach { status ->
                    PaperTextButton(
                        onClick = { onPick(status) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text(
                            stringResource(
                                when (status) {
                                    ReadingStatus.UNREAD -> R.string.status_unread
                                    ReadingStatus.READING -> R.string.status_reading
                                    ReadingStatus.FINISHED -> R.string.status_finished
                                },
                            ),
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            PaperTextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
internal fun libraryNoticeText(notice: LibraryNotice): String = when (notice.kind) {
    LibraryNoticeKind.REMOVAL_KEPT -> pluralStringResource(R.plurals.library_removal_kept, notice.count, notice.count)
    LibraryNoticeKind.REMOVAL_BLOCKED ->
        pluralStringResource(R.plurals.library_removal_blocked, notice.count, notice.count)
    LibraryNoticeKind.TAGS_ADDED -> pluralStringResource(R.plurals.library_tags_added, notice.count, notice.count)
    LibraryNoticeKind.TAGS_LIMITED -> pluralStringResource(R.plurals.library_tags_limited, notice.count, notice.count)
    LibraryNoticeKind.STATUS_SET -> pluralStringResource(R.plurals.library_status_set, notice.count, notice.count)
    LibraryNoticeKind.FAILED -> stringResource(R.string.library_selection_failed)
}

internal enum class LibrarySelectionDialog { ADD_TAGS, SET_STATUS, REMOVE }
