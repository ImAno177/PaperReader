package dev.paperreader.app.reader

import android.os.SystemClock
import androidx.annotation.MainThread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal class ReaderProgressDebounce(
    private val scope: CoroutineScope,
    private val save: suspend () -> Unit,
) {
    private var deadline = 0L
    private var job: Job? = null

    @MainThread
    fun schedule() {
        val waiting = deadline != 0L
        deadline = SystemClock.uptimeMillis() + SAVE_DELAY_MILLIS
        if (waiting) return
        job?.cancel()
        job = scope.launch {
            while (true) {
                val remaining = deadline - SystemClock.uptimeMillis()
                if (remaining <= 0L) break
                delay(remaining)
            }
            deadline = 0L
            save()
        }
    }

    @MainThread
    fun cancel() {
        deadline = 0L
        job?.cancel()
        job = null
    }

    private companion object {
        const val SAVE_DELAY_MILLIS = 750L
    }
}
