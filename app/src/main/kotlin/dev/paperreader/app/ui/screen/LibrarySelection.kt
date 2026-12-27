package dev.paperreader.app.ui.screen

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.paperreader.app.R
import dev.paperreader.app.ui.components.PaperTextButton
import dev.paperreader.app.ui.model.PaperCollectionUi
import dev.paperreader.app.ui.theme.PaperIcon
import dev.paperreader.app.ui.theme.PaperIconKey

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibrarySelectionTopBar(count: Int, onAddToCollection: () -> Unit, onClose: () -> Unit) {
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
