package dev.paperreader.app.continuereading

import android.content.Context
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import dev.paperreader.app.PaperReaderApplication
import dev.paperreader.app.R
import dev.paperreader.app.entry.continueReadingIntent
import dev.paperreader.app.widget.ContinueReadingWidgetProvider
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private const val SHORTCUT_ID = "continue_reading"
private val PUBLISH_DEBOUNCE = 1.seconds

@OptIn(FlowPreview::class)
internal suspend fun PaperReaderApplication.observeContinueReadingSurfaces() {
    logic.useCases.observeLibrary.subscribe()
        .debounce(PUBLISH_DEBOUNCE)
        .map { papers -> papers.continueReadingPaper()?.toContinueReadingSummary() }
        .distinctUntilChanged()
        .collect { summary ->
            publishContinueReadingShortcut(this, summary)
            ContinueReadingWidgetProvider.requestRefresh(this)
        }
}

internal fun publishContinueReadingShortcut(context: Context, summary: ContinueReadingSummary?) {
    if (summary == null) {
        ShortcutManagerCompat.removeDynamicShortcuts(context, listOf(SHORTCUT_ID))
        return
    }
    val shortcut = ShortcutInfoCompat.Builder(context, SHORTCUT_ID)
        .setShortLabel(context.getString(R.string.shortcut_continue_reading_short))
        .setLongLabel(context.getString(R.string.shortcut_continue_reading_long, summary.title))
        .setIcon(IconCompat.createWithResource(context, R.drawable.ic_paper_reader))
        .setIntent(continueReadingIntent(context))
        .build()
    ShortcutManagerCompat.setDynamicShortcuts(context, listOf(shortcut))
}
