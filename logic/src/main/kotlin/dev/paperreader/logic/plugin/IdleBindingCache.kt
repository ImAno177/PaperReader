package dev.paperreader.logic.plugin

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class IdleBindingCache<T : Any>(
    private val idleMillis: Long,
    private val scope: CoroutineScope,
    private val isUsable: (T) -> Boolean,
    private val close: (T) -> Unit,
) {
    private val lock = Any()
    private val opening = Mutex()
    private var current: Entry<T>? = null

    init {
        require(idleMillis > 0)
    }

    suspend fun <R> use(open: suspend () -> T, block: suspend (T) -> R): R {
        val entry = acquireCurrent() ?: opening.withLock {
            acquireCurrent() ?: Entry(open()).also { opened ->
                synchronized(lock) {
                    opened.users = 1
                    current = opened
                }
            }
        }
        try {
            return block(entry.value)
        } finally {
            release(entry)
        }
    }

    fun invalidate(value: T) {
        val stale = synchronized(lock) {
            val entry = current?.takeIf { it.value === value } ?: return
            current = null
            entry.idleClose?.cancel()
            entry.takeIf { it.users == 0 }
        }
        stale?.let { close(it.value) }
    }

    private fun acquireCurrent(): Entry<T>? {
        val unusable = synchronized(lock) {
            val entry = current ?: return null
            if (isUsable(entry.value)) {
                entry.users += 1
                entry.idleClose?.cancel()
                entry.idleClose = null
                return entry
            }
            current = null
            entry.idleClose?.cancel()
            entry.takeIf { it.users == 0 }
        }
        unusable?.let { close(it.value) }
        return null
    }

    private fun release(entry: Entry<T>) {
        val replaced = synchronized(lock) {
            entry.users -= 1
            if (entry.users > 0) return
            if (current === entry) {
                entry.idleClose = scope.launch {
                    delay(idleMillis)
                    closeIfIdle(entry)
                }
                return
            }
            entry
        }
        close(replaced.value)
    }

    private fun closeIfIdle(entry: Entry<T>) {
        val idle = synchronized(lock) {
            if (current !== entry || entry.users > 0) return
            current = null
            entry
        }
        close(idle.value)
    }

    private class Entry<T>(val value: T) {
        var users = 0
        var idleClose: Job? = null
    }
}
