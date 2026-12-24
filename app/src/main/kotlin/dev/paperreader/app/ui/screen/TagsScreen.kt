package dev.paperreader.app.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.paperreader.app.R
import dev.paperreader.app.ui.components.PaperStatePanel
import dev.paperreader.app.ui.components.PaperSurface
import dev.paperreader.app.ui.components.PaperTextButton
import dev.paperreader.app.ui.components.paperTextFieldColors
import dev.paperreader.app.ui.model.TagSummaryUi
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.theme.PaperIcon
import dev.paperreader.app.ui.theme.PaperIconKey
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.logic.domain.repository.DeleteTagResult
import dev.paperreader.logic.domain.repository.RenameTagResult
import java.util.concurrent.CancellationException
import kotlinx.coroutines.launch

@Composable
fun TagsScreen(
    tags: LoadState<List<TagSummaryUi>>,
    onRenameTag: suspend (Long, String) -> RenameTagResult,
    onDeleteTag: suspend (Long) -> DeleteTagResult,
    onBack: () -> Unit,
) {
    var editing by remember { mutableStateOf<TagSummaryUi?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var editorErrorRes by rememberSaveable { mutableStateOf<Int?>(null) }
    var saving by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<TagSummaryUi?>(null) }
    var deleteErrorRes by rememberSaveable { mutableStateOf<Int?>(null) }
    var deleting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun openEditor(tag: TagSummaryUi) {
        editing = tag
        name = tag.name
        editorErrorRes = null
    }

    MoreBranchScaffold(title = stringResource(R.string.tags_title), onBack = onBack) {
        when (tags) {
            LoadState.Loading -> item {
                PaperStatePanel(
                    title = stringResource(R.string.tags_loading),
                    loading = true,
                    compact = true,
                )
            }
            LoadState.Failed -> item {
                PaperStatePanel(
                    title = stringResource(R.string.tags_load_failed_short),
                    body = stringResource(R.string.tags_load_failed),
                    icon = PaperIconKey.ERROR,
                    compact = true,
                )
            }
            is LoadState.Ready -> if (tags.value.isEmpty()) {
                item {
                    PaperStatePanel(
                        title = stringResource(R.string.tags_empty_title),
                        body = stringResource(R.string.tags_empty),
                        icon = PaperIconKey.LIBRARY,
                        compact = true,
                    )
                }
            } else {
                items(tags.value, key = TagSummaryUi::id) { tag ->
                    TagRow(
                        tag = tag,
                        onRename = { openEditor(tag) },
                        onDelete = { deleteErrorRes = null; toDelete = tag },
                    )
                }
            }
        }
    }

    editing?.let { tag ->
        AlertDialog(
            onDismissRequest = { if (!saving) editing = null },
            title = { Text(stringResource(R.string.rename_tag)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        colors = paperTextFieldColors(),
                        value = name,
                        onValueChange = { name = it; editorErrorRes = null },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !saving,
                        singleLine = true,
                        label = { Text(stringResource(R.string.tag_name)) },
                        supportingText = { Text(stringResource(R.string.tag_name_limit, name.trim().length)) },
                    )
                    editorErrorRes?.let { Text(stringResource(it), color = PaperTheme.tokens.danger) }
                }
            },
            dismissButton = {
                PaperTextButton(onClick = { editing = null }, enabled = !saving) {
                    Text(stringResource(R.string.cancel))
                }
            },
            confirmButton = {
                PaperTextButton(
                    enabled = !saving && name.isNotBlank(),
                    onClick = {
                        scope.launch {
                            saving = true
                            editorErrorRes = null
                            try {
                                editorErrorRes = when (onRenameTag(tag.id, name)) {
                                    is RenameTagResult.Renamed,
                                    is RenameTagResult.Merged,
                                    -> null.also { editing = null }
                                    RenameTagResult.InvalidName -> R.string.tag_name_invalid
                                    RenameTagResult.NotFound -> R.string.tag_not_found
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                editorErrorRes = R.string.tag_save_failed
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

    toDelete?.let { tag ->
        AlertDialog(
            onDismissRequest = { if (!deleting) toDelete = null },
            title = { Text(stringResource(R.string.delete_tag_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.delete_tag_body, tag.name))
                    deleteErrorRes?.let { Text(stringResource(it), color = PaperTheme.tokens.danger) }
                }
            },
            dismissButton = {
                PaperTextButton(onClick = { toDelete = null }, enabled = !deleting) {
                    Text(stringResource(R.string.cancel))
                }
            },
            confirmButton = {
                PaperTextButton(
                    enabled = !deleting,
                    onClick = {
                        scope.launch {
                            deleting = true
                            deleteErrorRes = null
                            try {
                                when (onDeleteTag(tag.id)) {
                                    DeleteTagResult.Deleted,
                                    DeleteTagResult.NotFound,
                                    -> toDelete = null
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                deleteErrorRes = R.string.tag_delete_failed
                            } finally {
                                deleting = false
                            }
                        }
                    },
                ) {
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
}

@Composable
private fun TagRow(
    tag: TagSummaryUi,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    PaperSurface(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    tag.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    pluralStringResource(R.plurals.tag_paper_count, tag.paperCount, tag.paperCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = PaperTheme.tokens.inkMuted,
                )
            }
            IconButton(onClick = onRename, modifier = Modifier.size(48.dp)) {
                PaperIcon(
                    PaperIconKey.EDIT,
                    contentDescription = stringResource(R.string.rename_tag_accessibility, tag.name),
                )
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                PaperIcon(
                    PaperIconKey.DELETE,
                    contentDescription = stringResource(R.string.delete_tag_accessibility, tag.name),
                    tint = PaperTheme.tokens.danger,
                )
            }
        }
    }
}
