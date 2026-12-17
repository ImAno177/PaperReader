package dev.paperreader.logic.plugin

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test

class IdleBindingCacheTest {
    private class Binding(val id: Int) {
        var alive = true
    }

    private class Harness(scope: TestScope) {
        var opened = 0
        val closed = mutableListOf<Int>()
        val cache = IdleBindingCache<Binding>(
            idleMillis = 30_000,
            scope = scope.backgroundScope,
            isUsable = Binding::alive,
            close = { closed += it.id },
        )

        suspend fun use(block: suspend (Binding) -> Unit = {}): Binding {
            var used: Binding? = null
            cache.use(open = { Binding(++opened) }) { used = it; block(it) }
            return requireNotNull(used)
        }
    }

    @Test
    fun `requests inside the idle window share one binding`() = runTest {
        val harness = Harness(this)

        val first = harness.use()
        advanceTimeBy(29_000)
        val second = harness.use()

        assertSame(first, second)
        assertEquals(1, harness.opened)
        assertEquals(emptyList<Int>(), harness.closed)
    }

    @Test
    fun `an idle binding closes and the next request binds again`() = runTest {
        val harness = Harness(this)

        harness.use()
        advanceTimeBy(30_001)
        val next = harness.use()

        assertEquals(listOf(1), harness.closed)
        assertEquals(2, next.id)
    }

    @Test
    fun `concurrent first requests open one binding`() = runTest {
        val harness = Harness(this)
        val gate = CompletableDeferred<Unit>()

        val first = async { harness.use { gate.await() } }
        val second = async { harness.use { gate.await() } }
        runCurrent()
        gate.complete(Unit)

        assertSame(first.await(), second.await())
        assertEquals(1, harness.opened)
    }

    @Test
    fun `an invalidated binding closes after its last request and is not reused`() = runTest {
        val harness = Harness(this)
        val gate = CompletableDeferred<Unit>()

        var held: Binding? = null
        val running = async { harness.use { held = it; gate.await() } }
        runCurrent()
        harness.cache.invalidate(requireNotNull(held))
        assertEquals(emptyList<Int>(), harness.closed)
        gate.complete(Unit)
        running.await()
        val next = harness.use()

        assertEquals(listOf(1), harness.closed)
        assertEquals(2, next.id)
    }

    @Test
    fun `a dead binder is replaced instead of reused`() = runTest {
        val harness = Harness(this)

        val first = harness.use()
        first.alive = false
        val second = harness.use()

        assertNotSame(first, second)
        assertEquals(listOf(1), harness.closed)
    }
}
