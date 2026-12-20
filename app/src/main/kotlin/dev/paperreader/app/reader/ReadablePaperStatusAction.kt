package dev.paperreader.app.reader

import android.content.Context
import android.view.MenuItem
import android.widget.Toast
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleCoroutineScope
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.paperreader.app.R
import dev.paperreader.logic.PaperReaderLogic
import dev.paperreader.logic.domain.ReadingStatus
import dev.paperreader.logic.domain.WorkId
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class ReadablePaperStatusAction(
    private val context: Context,
    private val logic: PaperReaderLogic,
    private val workId: WorkId,
    private val scope: LifecycleCoroutineScope,
    private val menuItem: () -> MenuItem?,
) {
    private var status: ReadingStatus? = null

    fun observe(owner: LifecycleOwner) {
        scope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                logic.useCases.observeLibrary.subscribe(workId).collect { paper ->
                    status = paper?.readingState?.status
                    render(saved = paper != null)
                }
            }
        }
    }

    fun toggle() {
        val target = if (status == ReadingStatus.FINISHED) ReadingStatus.READING else ReadingStatus.FINISHED
        scope.launch {
            val changed = try {
                withContext(Dispatchers.IO) { logic.useCases.setReadingStatus.await(workId, target) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
            val message = when {
                !changed -> R.string.readable_reader_status_failed
                target == ReadingStatus.FINISHED -> R.string.readable_reader_marked_finished
                else -> R.string.readable_reader_marked_reading
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    private fun render(saved: Boolean) {
        val item = menuItem() ?: return
        item.isVisible = saved
        item.setTitle(
            if (status == ReadingStatus.FINISHED) {
                R.string.readable_reader_mark_reading
            } else {
                R.string.readable_reader_mark_finished
            },
        )
    }
}
