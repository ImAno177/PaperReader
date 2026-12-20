package dev.paperreader.app.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderReturnPointTest {
    @Test
    fun `a chain of jumps returns to where reading was before the first jump`() {
        val point = ReaderReturnPoint()

        assertTrue(point.jumpSucceeded(point.capture(currentScrollY = 1200, currentProgression = 0.30)))
        assertTrue(point.jumpSucceeded(point.capture(currentScrollY = 5400, currentProgression = 0.80)))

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
    fun `a superseded or missed later jump keeps the earlier confirmed origin`() {
        val point = ReaderReturnPoint()
        point.jumpSucceeded(point.capture(1200, 0.30))

        point.capture(5400, 0.80)
        point.jumpSucceeded(point.capture(7000, 0.90))

        assertEquals(ReaderReturnTarget.ScrollY(1200), point.take())
    }

    @Test
    fun `a layout change falls back to the saved progression`() {
        val point = ReaderReturnPoint()
        point.jumpSucceeded(point.capture(1200, 0.30))

        point.forgetScrollOffset()

        assertTrue(point.active)
        assertEquals(ReaderReturnTarget.Progression(0.30), point.take())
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
        val origin = point.capture(1200, 0.30)

        point.clear()

        assertFalse(point.jumpSucceeded(origin))
        assertNull(point.take())
    }

    @Test
    fun `a restored return point survives recreation and native citation links keep the first origin`() {
        val point = ReaderReturnPoint()
        point.restore(0.45)

        point.rememberIfAbsent(currentScrollY = 9000, currentProgression = 0.90)

        assertEquals(0.45, point.progression)
        assertEquals(ReaderReturnTarget.Progression(0.45), point.take())
    }
}
