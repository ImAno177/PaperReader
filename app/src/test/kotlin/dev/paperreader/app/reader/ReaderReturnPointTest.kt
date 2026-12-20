package dev.paperreader.app.reader

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderReturnPointTest {
    @Test
    fun `chained jumps step back one at a time in reverse order`() {
        val point = ReaderReturnPoint()

        assertTrue(point.jumpSucceeded(point.capture(currentScrollY = 1200, currentProgression = 0.30)))
        assertTrue(point.jumpSucceeded(point.capture(currentScrollY = 5400, currentProgression = 0.80)))

        assertEquals(ReaderReturnTarget.ScrollY(5400), point.take())
        assertTrue(point.active)
        assertEquals(ReaderReturnTarget.ScrollY(1200), point.take())
        assertFalse(point.active)
        assertNull(point.take())
    }

    @Test
    fun `a jump is not a return point until the reader confirms it`() {
        val point = ReaderReturnPoint()

        point.capture(1200, 0.30)

        assertFalse(point.active)
        assertNull(point.take())
    }

    @Test
    fun `a superseded first jump leaves no return point and the next confirmed jump records its own origin`() {
        val point = ReaderReturnPoint()

        point.capture(1200, 0.30)
        val replacement = point.capture(1250, 0.31)

        assertFalse(point.active)
        assertTrue(point.jumpSucceeded(replacement))
        assertEquals(ReaderReturnTarget.ScrollY(1250), point.take())
    }

    @Test
    fun `an unconfirmed later jump records no entry`() {
        val point = ReaderReturnPoint()
        point.jumpSucceeded(point.capture(1200, 0.30))

        point.capture(5400, 0.80)
        point.jumpSucceeded(point.capture(7000, 0.90))

        assertEquals(ReaderReturnTarget.ScrollY(7000), point.take())
        assertEquals(ReaderReturnTarget.ScrollY(1200), point.take())
        assertNull(point.take())
    }

    @Test
    fun `the stack keeps the twenty most recent origins and drops the oldest`() {
        val point = ReaderReturnPoint()

        for (index in 0..20) {
            point.jumpSucceeded(point.capture(currentScrollY = index, currentProgression = index / 100.0))
        }

        assertArrayEquals(DoubleArray(20) { (it + 1) / 100.0 }, point.progressions(), 0.0)
        for (index in 20 downTo 1) {
            assertEquals(ReaderReturnTarget.ScrollY(index), point.take())
        }
        assertFalse(point.active)
        assertNull(point.take())
    }

    @Test
    fun `a layout change falls back to the saved progression for every entry`() {
        val point = ReaderReturnPoint()
        point.jumpSucceeded(point.capture(1200, 0.30))
        point.jumpSucceeded(point.capture(5400, 0.80))

        point.forgetScrollOffset()

        assertTrue(point.active)
        assertEquals(ReaderReturnTarget.Progression(0.80), point.take())
        assertEquals(ReaderReturnTarget.Progression(0.30), point.take())
        assertNull(point.take())
    }

    @Test
    fun `a jump confirmed after a layout change keeps only the progression it captured`() {
        val point = ReaderReturnPoint()
        val origin = point.capture(1200, 0.30)

        point.forgetScrollOffset()

        assertTrue(point.jumpSucceeded(origin))
        assertEquals(ReaderReturnTarget.Progression(0.30), point.take())
    }

    @Test
    fun `a jump confirmed after the document reloads is ignored`() {
        val point = ReaderReturnPoint()
        point.jumpSucceeded(point.capture(800, 0.20))
        val origin = point.capture(1200, 0.30)

        point.clear()

        assertFalse(point.jumpSucceeded(origin))
        assertFalse(point.active)
        assertNull(point.take())
    }

    @Test
    fun `clear empties every entry`() {
        val point = ReaderReturnPoint()
        point.jumpSucceeded(point.capture(1200, 0.30))
        point.jumpSucceeded(point.capture(5400, 0.80))

        point.clear()

        assertFalse(point.active)
        assertArrayEquals(DoubleArray(0), point.progressions(), 0.0)
        assertNull(point.take())
    }

    @Test
    fun `an empty return point is inactive and has no target`() {
        val point = ReaderReturnPoint()

        assertFalse(point.active)
        assertNull(point.take())
    }

    @Test
    fun `a restored stack pops in reverse order and keeps only the newest twenty`() {
        val point = ReaderReturnPoint()
        point.restore(doubleArrayOf(0.30, 0.45))

        assertArrayEquals(doubleArrayOf(0.30, 0.45), point.progressions(), 0.0)
        assertEquals(ReaderReturnTarget.Progression(0.45), point.take())
        assertEquals(ReaderReturnTarget.Progression(0.30), point.take())
        assertNull(point.take())

        point.restore(DoubleArray(25) { it / 100.0 })

        assertArrayEquals(DoubleArray(20) { (it + 5) / 100.0 }, point.progressions(), 0.0)
    }

    @Test
    fun `a restored return point survives recreation and native citation links keep the first origin`() {
        val point = ReaderReturnPoint()
        point.restore(doubleArrayOf(0.45))

        point.rememberIfAbsent(currentScrollY = 9000, currentProgression = 0.90)

        assertArrayEquals(doubleArrayOf(0.45), point.progressions(), 0.0)
        assertEquals(ReaderReturnTarget.Progression(0.45), point.take())
        assertFalse(point.active)
    }

    @Test
    fun `remember if absent records an origin only when no entry exists`() {
        val point = ReaderReturnPoint()

        point.rememberIfAbsent(currentScrollY = 1200, currentProgression = 0.30)
        point.rememberIfAbsent(currentScrollY = 5400, currentProgression = 0.80)

        assertEquals(ReaderReturnTarget.ScrollY(1200), point.take())
        assertNull(point.take())
    }
}
