package dev.paperreader.app.library

import dev.paperreader.logic.domain.repository.RemovePaperResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class PendingPaperRemoval(val token: Long, val ids: Set<String>)

data class RemovalScheduleOutcome(
    val scheduled: Int,
    val blocked: Int,
    val reason: RemovePaperResult,
)

class PaperRemovalQueue(
    private val scope: CoroutineScope,
    private val preflight: suspend (String) -> RemovePaperResult,
    private val remove: suspend (String) -> RemovePaperResult,
    private val undoWindowMillis: Long = UNDO_WINDOW_MILLIS,
) {
    private class State(val pending: PendingPaperRemoval?, val committing: Set<String>) {
        val hidden: Set<String> get() = (pending?.ids.orEmpty()) + committing
    }

    private val lock = Any()
    private var current = State(pending = null, committing = emptySet())
    private var nextToken = 0L
    private var timer: Job? = null
    private val mutablePending = MutableStateFlow<PendingPaperRemoval?>(null)
    private val mutableHidden = MutableStateFlow<Set<String>>(emptySet())
    private val mutableFailures = MutableSharedFlow<Int>(extraBufferCapacity = 8)

    val pending: StateFlow<PendingPaperRemoval?> = mutablePending.asStateFlow()

    val hiddenIds: StateFlow<Set<String>> = mutableHidden.asStateFlow()

    val failures: SharedFlow<Int> = mutableFailures.asSharedFlow()

    suspend fun schedule(ids: List<String>): RemovalScheduleOutcome {
        val removable = LinkedHashSet<String>()
        var blocked = 0
        var reason: RemovePaperResult = RemovePaperResult.NotFound
        for (id in ids.distinct()) {
            when (val result = preflight(id)) {
                RemovePaperResult.Removed -> removable += id
                RemovePaperResult.NotFound -> Unit
                else -> {
                    if (blocked == 0) reason = result
                    blocked++
                }
            }
        }
        synchronized(lock) {
            val fresh = removable.filterTo(LinkedHashSet()) { id ->
                id !in current.hidden
            }
            if (fresh.isEmpty()) return RemovalScheduleOutcome(scheduled = 0, blocked = blocked, reason = reason)
            commitLocked(token = null)
            val token = ++nextToken
            publish(State(pending = PendingPaperRemoval(token, fresh), committing = current.committing))
            timer = scope.launch {
                delay(undoWindowMillis)
                synchronized(lock) { commitLocked(token) }
            }
            return RemovalScheduleOutcome(scheduled = fresh.size, blocked = blocked, reason = reason)
        }
    }

    fun undo(token: Long): Boolean = synchronized(lock) {
        if (current.pending?.token != token) return false
        timer?.cancel()
        timer = null
        publish(State(pending = null, committing = current.committing))
        true
    }

    fun commitNow(token: Long) {
        synchronized(lock) { commitLocked(token) }
    }

    private fun commitLocked(token: Long?) {
        val batch = current.pending?.takeIf { token == null || it.token == token } ?: return
        timer?.cancel()
        timer = null
        publish(State(pending = null, committing = current.committing + batch.ids))
        scope.launch {
            var kept = 0
            for (id in batch.ids) {
                val result = try {
                    remove(id)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
                if (result != RemovePaperResult.Removed && result != RemovePaperResult.NotFound) kept++
            }
            synchronized(lock) {
                publish(State(pending = current.pending, committing = current.committing - batch.ids))
            }
            if (kept > 0) mutableFailures.tryEmit(kept)
        }
    }

    private fun publish(next: State) {
        current = next
        mutablePending.value = next.pending
        mutableHidden.value = next.hidden
    }

    companion object {
        const val UNDO_WINDOW_MILLIS = 5_000L
    }
}
