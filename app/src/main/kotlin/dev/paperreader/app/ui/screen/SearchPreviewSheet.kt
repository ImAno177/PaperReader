package dev.paperreader.app.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.paperreader.app.R
import dev.paperreader.app.ui.components.PaperIdentityBlock
import dev.paperreader.app.ui.components.PaperPrimaryButton
import dev.paperreader.app.ui.components.PaperSecondaryButton
import dev.paperreader.app.ui.components.PaperSectionHeader
import dev.paperreader.app.ui.components.PaperSurface
import dev.paperreader.app.ui.components.displayAuthorName
import dev.paperreader.app.ui.components.paperTopRule
import dev.paperreader.app.ui.model.appLocale
import dev.paperreader.app.ui.model.SearchManifestationUi
import dev.paperreader.app.ui.model.SearchPaperUi
import dev.paperreader.app.ui.model.displayValue
import dev.paperreader.app.ui.model.safeWebUrlOrNull
import dev.paperreader.app.ui.model.toDisplayDateTime
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.logic.domain.IdentifierType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SearchPreviewSheet(
    result: SearchPaperUi,
    saving: Boolean,
    savedWorkId: String?,
    saveFailed: Boolean,
    linkOpenFailed: Boolean,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onOpenSaved: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    val secondaryIdentifiers = result.identifiers.filterNot { it.type == IdentifierType.DOI }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = PaperTheme.tokens.canvas,
        contentColor = PaperTheme.tokens.ink,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                PaperIdentityBlock(
                    source = result.sourceDisplayNames.joinToString(),
                    year = (result.publishedDate?.year ?: result.publicationYear)?.toString(),
                    identifier = result.primaryIdentifier
                        ?.takeUnless { it.type == IdentifierType.DOI }
                        ?.displayValue(),
                    title = result.title,
                    authors = result.authors.joinToString(transform = ::displayAuthorName).ifBlank {
                        stringResource(R.string.unknown_authors)
                    },
                    doi = result.identifiers.firstOrNull { it.type == IdentifierType.DOI }?.value,
                )
                result.citationMetrics?.let { metrics ->
                    PaperSurface(contentPadding = PaddingValues(12.dp)) {
                        Text(
                            pluralStringResource(R.plurals.search_preview_citations, metrics.count, metrics.count),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            stringResource(
                                R.string.search_preview_citation_source,
                                metrics.sourceDisplayName,
                                metrics.observedAt.toDisplayDateTime(appLocale()),
                            ),
                            color = PaperTheme.tokens.inkMuted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                PaperSurface {
                    PaperSectionHeader(stringResource(R.string.abstract_title))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        result.abstractText ?: stringResource(R.string.search_preview_no_abstract),
                        color = if (result.abstractText == null) PaperTheme.tokens.inkMuted else PaperTheme.tokens.ink,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                if (result.subjects.isNotEmpty()) {
                    SearchPreviewSection(stringResource(R.string.search_preview_subjects)) {
                        Text(result.subjects.joinToString(), color = PaperTheme.tokens.inkMuted)
                    }
                }
                if (result.manifestations.isNotEmpty()) {
                    SearchPreviewSection(stringResource(R.string.search_preview_versions)) {
                        result.manifestations.forEach { manifestation ->
                            SearchManifestationPreview(manifestation, onOpenUrl)
                        }
                    }
                }
                if (secondaryIdentifiers.isNotEmpty()) {
                    SearchPreviewSection(stringResource(R.string.identifiers_title)) {
                        Text(secondaryIdentifiers.joinToString(separator = "\n") { it.displayValue() })
                    }
                }
            }
            Surface(
                modifier = Modifier.paperTopRule(),
                color = PaperTheme.tokens.surface,
                tonalElevation = 0.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (savedWorkId == null) {
                        PaperPrimaryButton(
                            onClick = onSave,
                            enabled = !saving,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (saving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = LocalContentColor.current,
                                    strokeWidth = 2.dp,
                                )
                                Spacer(Modifier.size(8.dp))
                            }
                            Text(stringResource(if (saving) R.string.saving_paper else R.string.save_paper))
                        }
                    } else {
                        PaperPrimaryButton(
                            onClick = { onOpenSaved(savedWorkId) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.open_saved_paper))
                        }
                    }
                    if (saveFailed) {
                        Text(stringResource(R.string.save_failed), color = PaperTheme.tokens.danger)
                    }
                    if (linkOpenFailed) {
                        Text(stringResource(R.string.search_preview_link_failed), color = PaperTheme.tokens.danger)
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchPreviewSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PaperSectionHeader(title)
        content()
    }
}

@Composable
private fun SearchManifestationPreview(
    manifestation: SearchManifestationUi,
    onOpenUrl: (String) -> Unit,
) {
    val landingUrl = manifestation.landingPageUrl?.safeWebUrlOrNull()
    val pdfUrl = manifestation.pdfUrl?.safeWebUrlOrNull()
    PaperSurface(contentPadding = PaddingValues(12.dp)) {
        Text(
            listOfNotNull(
                manifestation.sourceDisplayName,
                manifestationTypeLabel(manifestation.type),
                manifestation.version,
            ).joinToString(" · "),
            style = MaterialTheme.typography.titleSmall,
        )
        manifestation.license?.let { license ->
            Text(
                stringResource(R.string.search_preview_license, license),
                color = PaperTheme.tokens.inkMuted,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (landingUrl != null || pdfUrl != null) {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                landingUrl?.let { url ->
                    PaperSecondaryButton(
                        onClick = { onOpenUrl(url) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.search_preview_source_page))
                    }
                }
                pdfUrl?.let { url ->
                    PaperSecondaryButton(
                        onClick = { onOpenUrl(url) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.search_preview_pdf))
                    }
                }
            }
        }
    }
}

