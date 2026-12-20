package dev.paperreader.app.reader

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ReadableFigureListTest {
    @Test
    fun `figure script reads captions as text and skips nested subfigures`() {
        val script = readableFigureListScript()

        assertTrue(script.contains("figure[id]"))
        assertTrue(script.contains("textContent"))
        assertTrue(script.contains("closest('figure[id]')"))
        assertTrue(script.contains("querySelectorAll('annotation, annotation-xml')"))
        assertFalse(script.contains("innerHTML"))
    }

    @Test
    fun `script result keeps only safe anchors with captions once each`() {
        val raw = """[
            {"id":"S3.F1","caption":"Figure 1: The Transformer"},
            {"id":"S3.T1","caption":"  "},
            {"id":"x');alert(1);('","caption":"Bad"},
            {"id":"S3.F1","caption":"Duplicate"},
            {"id":"S4.F2","caption":"${"c".repeat(400)}"}
        ]"""

        val entries = readableFigureEntriesFromScriptResult(raw)

        assertEquals(listOf("S3.F1", "S4.F2"), entries.map { it.anchor })
        assertEquals("Figure 1: The Transformer", entries.first().caption)
        assertEquals(160, entries.last().caption.length)
        assertTrue(entries.last().caption.endsWith("\u2026"))
        assertEquals(emptyList<ReadableFigureEntry>(), readableFigureEntriesFromScriptResult(null))
        assertEquals(emptyList<ReadableFigureEntry>(), readableFigureEntriesFromScriptResult("null"))
        assertEquals(emptyList<ReadableFigureEntry>(), readableFigureEntriesFromScriptResult("{\"id\":\"S1\"}"))
    }
}
