package dev.paperreader.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dev.paperreader.app.PaperReaderApplication
import dev.paperreader.app.R
import dev.paperreader.app.continuereading.ContinueReadingSummary
import dev.paperreader.app.continuereading.continueReadingPaper
import dev.paperreader.app.continuereading.toContinueReadingSummary
import dev.paperreader.app.entry.continueReadingIntent
import dev.paperreader.app.entry.launcherIntent
import java.util.concurrent.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

class ContinueReadingWidgetWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as PaperReaderApplication
        val summary = try {
            withContext(Dispatchers.IO) {
                app.logic.useCases.observeLibrary.subscribe().first()
                    .continueReadingPaper()
                    ?.toContinueReadingSummary()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        val manager = AppWidgetManager.getInstance(applicationContext)
        val ids = manager.getAppWidgetIds(ComponentName(applicationContext, ContinueReadingWidgetProvider::class.java))
        ids.forEach { id -> manager.updateAppWidget(id, buildContinueReadingViews(applicationContext, summary)) }
        return Result.success()
    }
}

internal fun buildContinueReadingViews(context: Context, summary: ContinueReadingSummary?): RemoteViews {
    if (summary == null) {
        return RemoteViews(context.packageName, R.layout.widget_continue_reading_empty).apply {
            setOnClickPendingIntent(R.id.widget_root, activityTap(context, launcherIntent(context), requestCode = 1))
        }
    }
    return RemoteViews(context.packageName, R.layout.widget_continue_reading).apply {
        setTextViewText(R.id.widget_title, summary.title)
        setTextViewText(
            R.id.widget_progress_text,
            context.getString(R.string.widget_continue_progress, summary.progressPercent),
        )
        setProgressBar(R.id.widget_progress, 100, summary.progressPercent, false)
        setOnClickPendingIntent(R.id.widget_root, activityTap(context, continueReadingIntent(context), requestCode = 2))
    }
}

private fun activityTap(context: Context, intent: Intent, requestCode: Int): PendingIntent = PendingIntent.getActivity(
    context,
    requestCode,
    intent,
    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
)
