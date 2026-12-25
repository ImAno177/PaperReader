package dev.paperreader.app.ui

import android.content.Context
import dev.paperreader.app.reader.PdfReaderActivity
import dev.paperreader.app.reader.READABLE_EXTRA_ANNOTATION_ID
import dev.paperreader.app.reader.ReadablePaperActivity
import dev.paperreader.app.ui.model.PaperUi
import dev.paperreader.app.ui.model.readingTarget
import dev.paperreader.logic.domain.ManifestationId
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.task.DownloadedPaper
import kotlin.coroutines.cancellation.CancellationException

internal suspend fun openPaperForReading(
    context: Context,
    paper: PaperUi,
    settings: AppShellSettings,
    downloadedPaper: suspend (String) -> DownloadedPaper?,
    annotationId: String? = null,
    resume: Boolean = false,
): Boolean {
    val target = paper.readingTarget(resume) ?: return false
    if (!target.pdf) {
        context.startActivity(
            ReadablePaperActivity.createIntent(
                context = context,
                workId = WorkId(paper.id),
                manifestationId = ManifestationId(target.manifestationId),
                title = paper.title,
                themePreset = settings.preset,
                themeKey = settings.themeKey,
                themeMode = settings.themeMode,
                showImagesInDescription = settings.showImagesInDescription,
            ).apply { annotationId?.let { putExtra(READABLE_EXTRA_ANNOTATION_ID, it) } },
        )
        return true
    }
    val downloaded = try {
        downloadedPaper(target.manifestationId)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    } ?: return false
    context.startActivity(
        PdfReaderActivity.createIntent(
            context = context,
            downloadedPaper = downloaded,
            workId = WorkId(paper.id),
            title = paper.title,
            themePreset = settings.preset,
            themeKey = settings.themeKey,
            themeMode = settings.themeMode,
        ),
    )
    return true
}
