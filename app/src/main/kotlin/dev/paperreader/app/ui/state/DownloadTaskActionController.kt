package dev.paperreader.app.ui.state

import dev.paperreader.app.download.DownloadWorkScheduler
import dev.paperreader.logic.PaperReaderLogic
import dev.paperreader.logic.task.CancelTaskResult
import dev.paperreader.logic.task.RemoveTaskResult
import dev.paperreader.logic.task.RetryDownloadResult
import dev.paperreader.logic.task.TaskId
import dev.paperreader.logic.task.TaskState
import java.util.concurrent.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal class DownloadTaskActionController(
    private val logic: PaperReaderLogic,
    private val downloadWorkScheduler: DownloadWorkScheduler,
    private val scope: CoroutineScope,
) {
    private val mutableState = MutableStateFlow(DownloadActionUiState())
    val state: StateFlow<DownloadActionUiState> = mutableState.asStateFlow()

    fun cancel(taskId: String) = performTaskAction(taskId) {
        val id = TaskId(taskId)
        when (logic.downloads.cancelDownload(id)) {
            is CancelTaskResult.Cancelled,
            is CancelTaskResult.AlreadyTerminal,
            -> downloadWorkScheduler.cancel(id)

            CancelTaskResult.NotFound -> Unit
        }
    }

    fun retry(taskId: String) = performTaskAction(taskId) {
        val id = TaskId(taskId)
        downloadWorkScheduler.cancel(id)
        when (val result = logic.downloads.retryDownload(id)) {
            is RetryDownloadResult.Enqueued -> downloadWorkScheduler.enqueue(result.task.id)
            is RetryDownloadResult.NotRetryable -> if (result.task.state in setOf(TaskState.QUEUED, TaskState.RUNNING)) {
                downloadWorkScheduler.enqueue(result.task.id)
            }
            is RetryDownloadResult.AlreadyDownloaded,
            RetryDownloadResult.NotFound,
            -> Unit
        }
    }

    fun remove(taskId: String) = performTaskAction(taskId) {
        val id = TaskId(taskId)
        downloadWorkScheduler.cancel(id)
        if (logic.downloads.removeDownloadTask(id) == RemoveTaskResult.Active) {
            downloadWorkScheduler.enqueue(id)
        }
    }

    private fun performTaskAction(taskId: String, action: suspend () -> Unit) {
        val started = synchronized(this) {
            val current = mutableState.value
            if (taskId in current.actingTaskIds) {
                false
            } else {
                mutableState.value = current.copy(
                    actingTaskIds = current.actingTaskIds + taskId,
                    failedTaskIds = current.failedTaskIds - taskId,
                )
                true
            }
        }
        if (!started) return
        scope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.update { current ->
                    current.copy(failedTaskIds = current.failedTaskIds + taskId)
                }
            } finally {
                mutableState.update { current ->
                    current.copy(actingTaskIds = current.actingTaskIds - taskId)
                }
            }
        }
    }
}
