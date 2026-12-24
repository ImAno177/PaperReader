package dev.paperreader.app.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.paperreader.app.R
import dev.paperreader.app.ui.components.PaperSurface
import dev.paperreader.app.ui.model.AppLanguageOption
import dev.paperreader.app.ui.theme.PaperIcon
import dev.paperreader.app.ui.theme.PaperIconKey
import dev.paperreader.app.ui.theme.PaperTheme

@Composable
fun AppLanguageScreen(
    selectedTag: String?,
    options: List<AppLanguageOption>,
    onLanguageChange: (String?) -> Unit,
    onBack: () -> Unit,
) {
    MoreBranchScaffold(title = stringResource(R.string.app_language_title), onBack = onBack) {
        item {
            PaperSurface(contentPadding = PaddingValues(0.dp)) {
                Column(modifier = Modifier.fillMaxWidth().selectableGroup()) {
                    options.forEachIndexed { index, option ->
                        if (index > 0) {
                            HorizontalDivider(
                                thickness = 1.dp,
                                color = PaperTheme.tokens.border.copy(alpha = 0.24f),
                            )
                        }
                        AppLanguageRow(
                            option = option,
                            selected = option.tag == selectedTag,
                            onSelect = { onLanguageChange(option.tag) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppLanguageRow(
    option: AppLanguageOption,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                option.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                option.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = PaperTheme.tokens.inkMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) {
            PaperIcon(
                PaperIconKey.DONE,
                contentDescription = null,
                tint = PaperTheme.tokens.ink,
            )
        }
    }
}
