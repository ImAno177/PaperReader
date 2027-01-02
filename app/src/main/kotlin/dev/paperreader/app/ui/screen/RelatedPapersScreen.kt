package dev.paperreader.app.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.paperreader.app.R
import dev.paperreader.app.ui.ProviderFailureKind
import dev.paperreader.app.ui.components.PaperAppBarTitle
import dev.paperreader.app.ui.components.PaperSecondaryButton
import dev.paperreader.app.ui.components.PaperStatePanel
import dev.paperreader.app.ui.components.openUriSafely
import dev.paperreader.app.ui.theme.PaperIcon
import dev.paperreader.app.ui.theme.PaperIconKey
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.logic.provider.PaperRelation

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RelatedPapersScreen(
    state: RelatedPapersUiState,
    onAction: (RelatedPapersAction) -> Unit,
    onOpenPaper: (String) -> Unit,
    onBack: () -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val uriHandler = LocalUriHandler.current
    var previewKey by rememberSaveable { mutableStateOf<String?>(null) }
    var previewLinkFailed by remember { mutableStateOf(false) }
    val references = state.relation == PaperRelation.REFERENCES
    state.results.firstOrNull { it.key == previewKey }?.let { result ->
        SearchPreviewSheet(
            result = result,
            saving = result.key in state.savingKeys,
            savedWorkId = state.savedWorkIds[result.key],
            saveFailed = result.key in state.saveFailedKeys,
            linkOpenFailed = previewLinkFailed,
            onDismiss = { previewKey = null },
            onSave = { onAction(RelatedPapersAction.Save(result)) },
            onOpenSaved = { workId ->
                previewKey = null
                onOpenPaper(workId)
            },
            onOpenUrl = { url -> previewLinkFailed = !uriHandler.openUriSafely(url) },
        )
    }
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                modifier = Modifier.paperScrolledHeaderRule(scrollBehavior),
                title = {
                    PaperAppBarTitle(
                        stringResource(if (references) R.string.related_references_title else R.string.related_citations_title),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        PaperIcon(PaperIconKey.BACK, contentDescription = stringResource(R.string.back))
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = topBarColors(),
            )
        },
        containerColor = PaperTheme.tokens.canvas,
    ) { padding ->
        val panelModifier = Modifier.fillMaxSize().padding(padding)
        val providerName = state.providerName.orEmpty()
        when {
            state.loading -> PaperStatePanel(
                title = stringResource(if (references) R.string.related_loading_references else R.string.related_loading_citations),
                loading = true,
                modifier = panelModifier,
            )
            state.problem != null -> PaperStatePanel(
                title = stringResource(
                    when (state.problem) {
                        RelatedPapersProblem.NOT_SAVED -> R.string.related_not_saved
                        RelatedPapersProblem.NO_PROVIDER -> R.string.related_no_provider_title
                        RelatedPapersProblem.NO_IDENTIFIER -> R.string.related_no_identifier_title
                    },
                ),
                body = when (state.problem) {
                    RelatedPapersProblem.NOT_SAVED -> null
                    RelatedPapersProblem.NO_PROVIDER -> stringResource(R.string.related_no_provider_body)
                    RelatedPapersProblem.NO_IDENTIFIER -> stringResource(R.string.related_no_identifier_body)
                },
                icon = PaperIconKey.ERROR,
                modifier = panelModifier,
            )
            state.results.isEmpty() && state.failure != null -> PaperStatePanel(
                title = failureText(state.failure, providerName),
                icon = PaperIconKey.ERROR,
                actionLabel = stringResource(R.string.retry),
                onAction = { onAction(RelatedPapersAction.Retry) },
                modifier = panelModifier,
            )
            state.results.isEmpty() -> PaperStatePanel(
                title = stringResource(if (references) R.string.related_empty_references else R.string.related_empty_citations),
                body = stringResource(R.string.related_empty_body, providerName),
                modifier = panelModifier,
            )
            else -> LazyColumn(
                modifier = panelModifier,
                contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 32.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "related-source") { RelatedPapersSource(providerName) }
                items(state.results, key = { it.key }) { result ->
                    SearchResultCard(
                        result = result,
                        saving = result.key in state.savingKeys,
                        savedWorkId = state.savedWorkIds[result.key],
                        saveFailed = result.key in state.saveFailedKeys,
                        onPreview = {
                            previewLinkFailed = false
                            previewKey = result.key
                        },
                        onSave = { onAction(RelatedPapersAction.Save(result)) },
                        onOpen = onOpenPaper,
                    )
                }
                item(key = "related-footer") {
                    RelatedPapersFooter(state, providerName, onAction)
                }
            }
        }
    }
}

@Composable
private fun RelatedPapersFooter(
    state: RelatedPapersUiState,
    providerName: String,
    onAction: (RelatedPapersAction) -> Unit,
) {
    Box(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) {
        when {
            state.loadingMore -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            state.failure != null -> PaperStatePanel(
                title = failureText(state.failure, providerName),
                compact = true,
                actionLabel = stringResource(R.string.retry),
                onAction = { onAction(RelatedPapersAction.LoadMore) },
            )
            state.canLoadMore -> PaperSecondaryButton(onClick = { onAction(RelatedPapersAction.LoadMore) }) {
                Text(stringResource(R.string.related_load_more))
            }
            else -> RelatedPapersSource(providerName)
        }
    }
}

@Composable
private fun RelatedPapersSource(providerName: String) {
    Text(
        stringResource(R.string.related_source, providerName),
        style = MaterialTheme.typography.bodySmall,
        color = PaperTheme.tokens.inkMuted,
    )
}

@Composable
private fun failureText(kind: ProviderFailureKind, providerName: String): String = stringResource(
    when (kind) {
        ProviderFailureKind.RATE_LIMITED -> R.string.provider_rate_limited
        ProviderFailureKind.UNAVAILABLE -> R.string.provider_unavailable
        ProviderFailureKind.INVALID_RESPONSE -> R.string.provider_invalid_response
    },
    providerName,
)
