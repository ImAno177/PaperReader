package dev.paperreader.logic.plugin

import java.util.concurrent.atomic.AtomicBoolean

internal class SourceConnectionState<T : Any>(
    private val unbind: () -> Unit,
    private val onLost: (T) -> Unit,
    private val settle: (Result<T>) -> Boolean,
) {
    private val closed = AtomicBoolean(false)
    private val settled = AtomicBoolean(false)
    private var bound: T? = null

    fun connected(value: T?) {
        if (value == null) {
            fail(SourceExtensionProtocolException("Invalid source binder"))
            return
        }
        if (settled.compareAndSet(false, true)) {
            bound = value
            if (settle(Result.success(value))) return
            bound = null
        } else {
            lose()
        }
        close()
    }

    fun disconnected() = lose()

    fun died() {
        lose()
        fail(SourceExtensionProtocolException("Source binding died"))
    }

    fun fail(error: Throwable) {
        close()
        if (settled.compareAndSet(false, true)) settle(Result.failure(error))
    }

    fun cancel() {
        settled.set(true)
        close()
    }

    fun close() {
        if (closed.compareAndSet(false, true)) runCatching(unbind)
    }

    private fun lose() {
        bound?.let(onLost)
    }
}
