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

        val firstHadOrigin = point.beginJump(currentScrollY = 1200, currentProgression = 0.30)
        point.finishJump(found = true, hadOrigin = firstHadOrigin)
        val secondHadOrigin = point.beginJump(currentScrollY = 5400, currentProgression = 0.80)
        point.finishJump(found = true, hadOrigin = secondHadOrigin)

        assertFalse(firstHadOrigin)
        assertTrue(secondHadOrigin)
        assertEquals(ReaderReturnTarget.ScrollY(1200), point.take())
        assertFalse(point.active)
        assertNull(point.take())
    }

    @Test
    fun `a first jump that misses its target leaves no return point`() {
        val point = ReaderReturnPoint()

        point.finishJump(found = false, hadOrigin = point.beginJump(1200, 0.30))

        assertFalse(point.active)
        assertNull(point.take())
    }

    @Test
    fun `a later jump that misses keeps the original return point`() {
        val point = ReaderReturnPoint()
        point.finishJump(found = true, hadOrigin = point.beginJump(1200, 0.30))

        point.finishJump(found = false, hadOrigin = point.beginJump(5400, 0.80))

        assertEquals(ReaderReturnTarget.ScrollY(1200), point.take())
    }

    @Test
    fun `a layout change falls back to the saved progression`() {
        val point = ReaderReturnPoint()
        point.finishJump(found = true, hadOrigin = point.beginJump(1200, 0.30))

        point.forgetScrollOffset()

        assertTrue(point.active)
        assertEquals(ReaderReturnTarget.Progression(0.30), point.take())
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
