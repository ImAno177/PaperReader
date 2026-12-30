package dev.paperreader.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import dev.paperreader.app.PaperReaderApplication
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.launch

class ContinueReadingWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        requestRefresh(context)
    }

    companion object {
        private const val WORK_NAME = "continue_reading_widget_refresh"
        private const val REFRESH_DELAY_SECONDS = 10L

        fun requestRefresh(context: Context) {
            val app = context.applicationContext as? PaperReaderApplication ?: return
            app.applicationIoScope.launch { enqueueRefresh(app) }
        }

        internal fun enqueueRefresh(context: Context) {
            val hasWidgets = AppWidgetManager.getInstance(context)
                .getAppWidgetIds(ComponentName(context, ContinueReadingWidgetProvider::class.java))
                .isNotEmpty()
            if (!hasWidgets) return
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<ContinueReadingWidgetWorker>()
                    .setInitialDelay(REFRESH_DELAY_SECONDS, TimeUnit.SECONDS)
                    .build(),
            )
        }
    }
}
