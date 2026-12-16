package dev.paperreader.app.ui.screen

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.paperreader.app.R
import dev.paperreader.app.reader.ReadablePaperHtmlFileGateway
import dev.paperreader.app.reader.readablePaperHtmlFileName
import dev.paperreader.app.reader.writeReadablePaperExportHtml
import dev.paperreader.app.ui.components.PaperSecondaryButton
import dev.paperreader.app.ui.theme.PaperIcon
import dev.paperreader.app.ui.theme.PaperIconKey
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.logic.reader.ReadablePaperDocument
import dev.paperreader.logic.reader.ReadablePaperFailure
import dev.paperreader.logic.reader.ReadablePaperResult
import java.util.concurrent.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ReadableHtmlDownloadAction(
    manifestationId: String,
    onLoadReadablePaper: suspend (String?) -> ReadablePaperResult,
    onReadReadableAsset: suspend (ReadablePaperDocument, String) -> ByteArray? = { _, _ -> null },
    onError: (Int?) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var preparing by remember(manifestationId) { mutableStateOf(false) }
    var writing by remember(manifestationId) { mutableStateOf(false) }
    var offlineRetained by remember(manifestationId) { mutableStateOf(false) }
    var pendingDocument by remember(manifestationId) { mutableStateOf<ReadablePaperDocument?>(null) }
    var pendingDocumentSha256 by rememberSaveable(manifestationId) { mutableStateOf<String?>(null) }
    val createDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/html"),
    ) { destination ->
        val preparedDocument = pendingDocument
        val documentSha256 = pendingDocumentSha256
        pendingDocument = null
        pendingDocumentSha256 = null
        if (destination == null) {
            writing = false
            return@rememberLauncherForActivityResult
        }
        writing = true
        scope.launch {
            try {
                val expectedHash = checkNotNull(documentSha256) { "The selected document hash is missing" }
                val document = preparedDocument ?: checkNotNull(
                    withContext(Dispatchers.IO) {
                        (onLoadReadablePaper(expectedHash) as? ReadablePaperResult.Ready)?.document
                    },
                ) { "The selected readable document is no longer available" }.also {
                    offlineRetained = it.keptForOffline
                }
                check(document.documentSha256 == expectedHash) { "The selected readable document changed" }
                withContext(Dispatchers.IO) {
                    ReadablePaperHtmlFileGateway(context.contentResolver).write(destination) { output ->
                        writeReadablePaperExportHtml(
                            document = document,
                            readAsset = { asset ->
                                checkNotNull(onReadReadableAsset(document, asset.id)) {
                                    "Readable asset bytes are missing: ${asset.id}"
                                }
                            },
                            output = output,
                        )
                    }
                }
                Toast.makeText(
                    context,
                    if (offlineRetained) {
                        R.string.readable_reader_html_saved_offline
                    } else {
                        R.string.readable_reader_html_saved_external_only
                    },
                    Toast.LENGTH_LONG,
                ).show()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                onError(R.string.readable_reader_html_save_failed)
            } finally {
                writing = false
            }
        }
    }
    val busy = preparing || pendingDocumentSha256 != null || writing
    PaperSecondaryButton(
        enabled = !busy,
        onClick = {
            if (busy) return@PaperSecondaryButton
            scope.launch {
                preparing = true
                onError(null)
                try {
                    when (val result = withContext(Dispatchers.IO) { onLoadReadablePaper(null) }) {
                        is ReadablePaperResult.Ready -> {
                            offlineRetained = result.document.keptForOffline || try {
                                withContext(Dispatchers.IO) {
                                    (onLoadReadablePaper(result.document.documentSha256) as? ReadablePaperResult.Ready)
                                        ?.document
                                        ?.let { retainedDocument ->
                                            retainedDocument.documentSha256 == result.document.documentSha256 &&
                                                retainedDocument.keptForOffline
                                        } == true
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                false
                            }
                            pendingDocument = result.document
                            pendingDocumentSha256 = result.document.documentSha256
                            createDocument.launch(readablePaperHtmlFileName(result.document))
                        }
                        is ReadablePaperResult.Unavailable -> onError(result.reason.messageResource())
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    pendingDocument = null
                    pendingDocumentSha256 = null
                    onError(R.string.readable_reader_html_save_failed)
                } finally {
                    preparing = false
                }
            }
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                color = PaperTheme.tokens.ink,
                strokeWidth = 2.dp,
            )
        } else {
            PaperIcon(PaperIconKey.DOWNLOAD, contentDescription = null)
        }
        Spacer(Modifier.size(8.dp))
        Text(
            stringResource(
                if (busy) {
                    R.string.readable_reader_html_preparing
                } else {
                    R.string.readable_reader_download_html
                },
            ),
        )
    }
}

private fun ReadablePaperFailure.messageResource(): Int = when (this) {
    ReadablePaperFailure.PAPER_NOT_FOUND -> R.string.readable_reader_paper_missing
    ReadablePaperFailure.MANIFESTATION_NOT_FOUND -> R.string.readable_reader_manifestation_missing
    ReadablePaperFailure.UNSUPPORTED_SOURCE -> R.string.readable_reader_unsupported
    ReadablePaperFailure.UNVERSIONED_SOURCE -> R.string.readable_reader_unversioned
    ReadablePaperFailure.SOURCE_NOT_FOUND -> R.string.readable_reader_source_missing
    ReadablePaperFailure.RATE_LIMITED -> R.string.readable_reader_rate_limited
    ReadablePaperFailure.OFFLINE_OR_UNAVAILABLE -> R.string.readable_reader_offline
    ReadablePaperFailure.RESPONSE_TOO_LARGE -> R.string.readable_reader_too_large
    ReadablePaperFailure.INVALID_RESPONSE -> R.string.readable_reader_invalid
}
