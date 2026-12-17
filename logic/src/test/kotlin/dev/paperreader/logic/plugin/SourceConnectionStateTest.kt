package dev.paperreader.logic.plugin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceConnectionStateTest {
    private class Harness(private val callerWaiting: Boolean = true) {
        var unbinds = 0
        val lost = mutableListOf<String>()
        val settled = mutableListOf<Result<String>>()
        val state = SourceConnectionState<String>(
            unbind = { unbinds += 1 },
            onLost = { lost += it },
            settle = { result ->
                settled += result
                callerWaiting
            },
        )
    }

    @Test
    fun `a disconnect after connecting invalidates the bound service`() {
        val harness = Harness()

        harness.state.connected("source")
        harness.state.disconnected()

        assertEquals(listOf(Result.success("source")), harness.settled)
        assertEquals(listOf("source"), harness.lost)
        assertEquals(0, harness.unbinds)
    }

    @Test
    fun `a binding that dies after connecting is invalidated and unbound once`() {
        val harness = Harness()

        harness.state.connected("source")
        harness.state.died()
        harness.state.close()

        assertEquals(listOf("source"), harness.lost)
        assertEquals(1, harness.settled.size)
        assertEquals(1, harness.unbinds)
    }

    @Test
    fun `a binding that dies before connecting fails the caller`() {
        val harness = Harness()

        harness.state.died()

        assertEquals(emptyList<String>(), harness.lost)
        assertTrue(harness.settled.single().exceptionOrNull() is SourceExtensionProtocolException)
        assertEquals(1, harness.unbinds)
    }

    @Test
    fun `a reconnect after the first connection invalidates and unbinds`() {
        val harness = Harness()

        harness.state.connected("source")
        harness.state.connected("restarted")

        assertEquals(listOf("source"), harness.lost)
        assertEquals(1, harness.settled.size)
        assertEquals(1, harness.unbinds)
    }

    @Test
    fun `a connection after cancellation is unbound without settling`() {
        val harness = Harness()

        harness.state.cancel()
        harness.state.connected("source")

        assertEquals(emptyList<Result<String>>(), harness.settled)
        assertEquals(emptyList<String>(), harness.lost)
        assertEquals(1, harness.unbinds)
    }

    @Test
    fun `a connection the caller no longer waits for is unbound`() {
        val harness = Harness(callerWaiting = false)

        harness.state.connected("source")
        harness.state.disconnected()

        assertEquals(emptyList<String>(), harness.lost)
        assertEquals(1, harness.unbinds)
    }

    @Test
    fun `an invalid binder fails the caller and unbinds`() {
        val harness = Harness()

        harness.state.connected(null)

        assertTrue(harness.settled.single().isFailure)
        assertEquals(1, harness.unbinds)
    }
}
