package dev.paperreader.app.ui.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.paperreader.app.R
import dev.paperreader.app.ui.components.PaperPrimaryButton
import dev.paperreader.app.ui.components.PaperSecondaryButton
import dev.paperreader.app.ui.components.PaperSurface
import dev.paperreader.app.ui.components.PaperTextButton
import dev.paperreader.app.ui.components.StatusBadge
import dev.paperreader.app.ui.components.openUriSafely
import dev.paperreader.app.ui.model.appLocale
import dev.paperreader.app.ui.model.ManifestationUi
import dev.paperreader.app.ui.model.displayProviderName
import dev.paperreader.app.ui.model.formatFileSize
import dev.paperreader.app.ui.model.safeWebUrlOrNull
import dev.paperreader.app.ui.model.toDisplayDate
import dev.paperreader.app.ui.theme.PaperIcon
import dev.paperreader.app.ui.theme.PaperIconKey
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.app.ui.theme.PaperThemeMode
import dev.paperreader.app.ui.theme.PaperThemePreset
import dev.paperreader.app.ui.theme.primaryForeground
import dev.paperreader.logic.domain.LOCAL_PDF_SOURCE_ID
import dev.paperreader.logic.reader.ReadablePaperCacheReadiness
import dev.paperreader.logic.reader.ReadablePaperDocument
import dev.paperreader.logic.reader.ReadablePaperResult
import dev.paperreader.logic.task.DeleteDownloadResult
import dev.paperreader.logic.task.DownloadedPaper
import dev.paperreader.logic.task.PaperTask
import dev.paperreader.logic.task.TaskState
import java.util.concurrent.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun MobileReadAction(
    workId: String,
    paperTitle: String,
    themePreset: PaperThemePreset,
    themeKey: String,
    themeMode: PaperThemeMode,
    manifestationId: String,
    showImagesInDescription: Boolean = true,
) {
    val context = LocalContext.current
    PaperPrimaryButton(
        onClick = {
            openReadablePaper(
                context = context,
                workId = workId,
                manifestationId = manifestationId,
                paperTitle = paperTitle,
                themePreset = themePreset,
                themeKey = themeKey,
                themeMode = themeMode,
                showImagesInDescription = showImagesInDescription,
            )
        },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) {
        Text(stringResource(R.string.read_mobile_version))
    }
}

@Composable
internal fun ManifestationCard(
    workId: String,
    paperTitle: String,
    themePreset: PaperThemePreset,
    themeKey: String,
    themeMode: PaperThemeMode,
    manifestation: ManifestationUi,
    task: PaperTask?,
    requesting: Boolean,
    requestFailed: Boolean,
    showMobileReadAction: Boolean = true,
    showImagesInDescription: Boolean = true,
    readableCacheReadiness: ReadablePaperCacheReadiness? = null,
    onRequestDownload: () -> Unit,
    onGetDownloadedPaper: suspend () -> DownloadedPaper?,
    onLoadReadablePaper: suspend (String?) -> ReadablePaperResult,
    onReadReadableAsset: suspend (ReadablePaperDocument, String) -> ByteArray?,
    onDeleteDownload: suspend () -> DeleteDownloadResult,
) {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val landingPageUrl = manifestation.landingPageUrl?.safeWebUrlOrNull()
    val pdfUrl = manifestation.pdfUrl?.safeWebUrlOrNull()
    var opening by remember(manifestation.id) { mutableStateOf(false) }
    var deleting by remember(manifestation.id) { mutableStateOf(false) }
    var showDeleteDialog by rememberSaveable(manifestation.id) { mutableStateOf(false) }
    var showMoreOptions by rememberSaveable(manifestation.id) { mutableStateOf(false) }
    var actionErrorRes by rememberSaveable(manifestation.id) { mutableStateOf<Int?>(null) }
    val active = requesting || task?.state in setOf(TaskState.QUEUED, TaskState.RUNNING)
    val downloadFailed = requestFailed || task?.state == TaskState.FAILED
    val isImportedLocalPdf = manifestation.source == LOCAL_PDF_SOURCE_ID
    val supportsMobileReading = manifestation.source.equals("arxiv", ignoreCase = true)
    val openLocalCopy: () -> Unit = {
        scope.launch {
            opening = true
            actionErrorRes = null
            try {
                val downloaded = onGetDownloadedPaper()
                if (downloaded == null) {
                    actionErrorRes = if (isImportedLocalPdf) {
                        R.string.imported_local_pdf_missing
                    } else {
                        R.string.local_pdf_missing
                    }
                } else {
                    openDownloadedPdf(
                        context = context,
                        downloadedPaper = downloaded,
                        workId = workId,
                        paperTitle = paperTitle,
                        themePreset = themePreset,
                        themeKey = themeKey,
                        themeMode = themeMode,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                actionErrorRes = R.string.open_local_pdf_failed
            } finally {
                opening = false
            }
        }
    }
    val localCopyButtonLabel = stringResource(
        if (opening) R.string.opening_pdf
        else if (isImportedLocalPdf) R.string.open_imported_local_pdf
        else R.string.open_downloaded_pdf,
    )
    val localCopyButtonContent: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        PaperIcon(PaperIconKey.OFFLINE, contentDescription = null)
        Spacer(Modifier.size(8.dp))
        Text(localCopyButtonLabel)
    }
    PaperSurface {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (isImportedLocalPdf) {
                        stringResource(R.string.manifestation_imported_pdf)
                    } else {
                        manifestationTypeLabel(manifestation.type)
                    },
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = manifestation.source.displayProviderName(),
                    style = MaterialTheme.typography.labelLarge,
                    color = PaperTheme.tokens.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val versionAndDate = listOfNotNull(
                manifestation.version?.let { stringResource(R.string.version_label, it) },
                manifestation.publishedDate?.toDisplayDate(appLocale()),
            ).joinToString(" · ")
            if (versionAndDate.isNotEmpty()) {
                Text(
                    text = versionAndDate,
                    style = MaterialTheme.typography.bodySmall,
                    color = PaperTheme.tokens.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (manifestation.localCopy != null || (supportsMobileReading && readableCacheReadiness != null)) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    manifestation.localCopy?.let { localCopy ->
                        StatusBadge(
                            text = stringResource(
                                if (isImportedLocalPdf) R.string.local_file_size else R.string.downloaded_file_size,
                                formatFileSize(localCopy.byteLength, appLocale()),
                            ),
                            color = PaperTheme.tokens.success,
                        )
                    }
                    if (supportsMobileReading && readableCacheReadiness != null) {
                        val readiness = readableCacheReadiness
                        val htmlStatus = when {
                            readiness.keptForOffline -> R.string.manifestation_html_kept_offline
                            readiness.cached -> R.string.manifestation_html_cached
                            else -> R.string.manifestation_html_not_cached
                        }
                        StatusBadge(
                            text = stringResource(htmlStatus),
                            color = when {
                                readiness.keptForOffline -> PaperTheme.tokens.success
                                readiness.cached -> PaperTheme.tokens.warning
                                else -> PaperTheme.tokens.inkMuted
                            },
                        )
                    }
                }
            }
            when (val license = manifestation.license?.takeIf(String::isNotBlank)) {
                null -> if (supportsMobileReading) {
                    Text(
                        text = stringResource(R.string.license_available_in_mobile_source),
                        style = MaterialTheme.typography.labelMedium,
                        color = PaperTheme.tokens.inkMuted,
                    )
                }
                else -> Text(
                    text = stringResource(R.string.license_label, license),
                    style = MaterialTheme.typography.labelMedium,
                    color = PaperTheme.tokens.inkMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (active) {
            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = if (task?.state == TaskState.RUNNING) {
                        stringResource(R.string.download_running, (task.progress * 100).toInt())
                    } else {
                        stringResource(R.string.download_queued)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = PaperTheme.tokens.inkMuted,
                )
                val progressModifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(PaperTheme.tokens.cornerRadius / 2))
                if (task?.state == TaskState.RUNNING) {
                    LinearProgressIndicator(
                        progress = { task.progress.toFloat() },
                        modifier = progressModifier,
                        color = PaperTheme.tokens.primaryForeground,
                        trackColor = PaperTheme.tokens.surfaceMuted,
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = progressModifier,
                        color = PaperTheme.tokens.primaryForeground,
                        trackColor = PaperTheme.tokens.surfaceMuted,
                    )
                }
            }
        }
        if (downloadFailed) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = downloadFailureMessage(task?.failureCode),
                color = PaperTheme.tokens.danger,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        actionErrorRes?.let { errorRes ->
            Spacer(Modifier.height(10.dp))
            Text(stringResource(errorRes), color = PaperTheme.tokens.danger)
        }
        if (supportsMobileReading || landingPageUrl != null || pdfUrl != null || manifestation.localCopy != null) {
            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (supportsMobileReading && showMobileReadAction) {
                    MobileReadAction(
                        workId = workId,
                        paperTitle = paperTitle,
                        themePreset = themePreset,
                        themeKey = themeKey,
                        themeMode = themeMode,
                        manifestationId = manifestation.id,
                        showImagesInDescription = showImagesInDescription,
                    )
                }
                if (manifestation.localCopy != null) {
                    if (supportsMobileReading) {
                        PaperSecondaryButton(
                            enabled = !opening && !deleting,
                            onClick = openLocalCopy,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            content = localCopyButtonContent,
                        )
                    } else {
                        PaperPrimaryButton(
                            enabled = !opening && !deleting,
                            onClick = openLocalCopy,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            content = localCopyButtonContent,
                        )
                    }
                } else if (pdfUrl != null) {
                    val downloadAction = {
                        actionErrorRes = null
                        onRequestDownload()
                    }
                    val downloadContent: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
                        PaperIcon(PaperIconKey.DOWNLOAD, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text(
                            stringResource(
                                when {
                                    active -> R.string.download_in_progress
                                    downloadFailed -> R.string.retry_pdf_download
                                    else -> R.string.download_pdf
                                },
                            ),
                        )
                    }
                    if (supportsMobileReading) {
                        PaperSecondaryButton(
                            enabled = !active,
                            onClick = downloadAction,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            content = downloadContent,
                        )
                    } else {
                        PaperPrimaryButton(
                            enabled = !active,
                            onClick = downloadAction,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            content = downloadContent,
                        )
                    }
                }
                if (supportsMobileReading) {
                    ReadableHtmlDownloadAction(
                        manifestationId = manifestation.id,
                        onLoadReadablePaper = onLoadReadablePaper,
                        onReadReadableAsset = onReadReadableAsset,
                        onError = { actionErrorRes = it },
                    )
                }
                val hasMoreOptions = manifestation.localCopy != null || pdfUrl != null || landingPageUrl != null
                if (hasMoreOptions) {
                    PaperTextButton(
                        onClick = { showMoreOptions = !showMoreOptions },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text(
                            stringResource(
                                if (showMoreOptions) R.string.fewer_file_options else R.string.more_file_options,
                            ),
                        )
                    }
                }
                AnimatedVisibility(
                    visible = showMoreOptions,
                    enter = expandVertically(tween(180, easing = FastOutSlowInEasing)) + fadeIn(tween(160)),
                    exit = shrinkVertically(tween(160, easing = FastOutSlowInEasing)) + fadeOut(tween(120)),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (manifestation.localCopy != null) {
                            PaperSecondaryButton(
                                enabled = !opening && !deleting,
                                onClick = { showDeleteDialog = true },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) {
                                PaperIcon(PaperIconKey.DELETE, contentDescription = null)
                                Spacer(Modifier.size(8.dp))
                                Text(stringResource(R.string.delete_local_copy))
                            }
                        }
                        pdfUrl?.let { url ->
                            PaperSecondaryButton(
                                onClick = { uriHandler.openUriSafely(url) },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) {
                                PaperIcon(PaperIconKey.OPEN_EXTERNAL, contentDescription = null)
                                Spacer(Modifier.size(8.dp))
                                Text(stringResource(R.string.open_pdf_source))
                            }
                        }
                        landingPageUrl?.let { url ->
                            PaperSecondaryButton(
                                onClick = { uriHandler.openUriSafely(url) },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) {
                                PaperIcon(PaperIconKey.OPEN_EXTERNAL, contentDescription = null)
                                Spacer(Modifier.size(8.dp))
                                Text(stringResource(R.string.open_landing_page))
                            }
                        }
                    }
                }
            }
        }
    }
    if (showDeleteDialog) {
        ManifestationDeleteDialog(
            isImportedLocalPdf = isImportedLocalPdf,
            deleting = deleting,
            onDismiss = { showDeleteDialog = false },
            onConfirmDelete = {
                scope.launch {
                    deleting = true
                    actionErrorRes = null
                    try {
                        when (onDeleteDownload()) {
                            DeleteDownloadResult.Deleted,
                            DeleteDownloadResult.NotFound,
                            -> showDeleteDialog = false

                            DeleteDownloadResult.ActiveTask -> {
                                actionErrorRes = R.string.delete_download_active
                                showDeleteDialog = false
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        actionErrorRes = R.string.delete_local_copy_failed
                        showDeleteDialog = false
                    } finally {
                        deleting = false
                    }
                }
            },
        )
    }
}
