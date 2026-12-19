package dev.paperreader.app.reader

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ReadableCitationPreviewTest {
    @Test
    fun `citation script reads only the verified bibliography entry`() {
        val script = readableCitationTextScript("bib.bib12")

        assertTrue(script.contains("document.getElementById('bib.bib12')"))
        assertTrue(script.contains("textContent"))
        assertTrue(script.contains("querySelectorAll('annotation, annotation-xml')"))
        assertFalse(script.contains("innerHTML"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `citation script rejects an anchor outside the bibliography`() {
        readableCitationTextScript("S3');alert(1);('")
    }

    @Test
    fun `script result becomes bounded plain text or nothing`() {
        assertEquals("Vaswani et al. Attention is all you need.", readableCitationTextFromScriptResult("\"Vaswani et al. Attention is all you need.\""))
        assertNull(readableCitationTextFromScriptResult(null))
        assertNull(readableCitationTextFromScriptResult("null"))
        assertNull(readableCitationTextFromScriptResult("\"   \""))
        assertNull(readableCitationTextFromScriptResult("42"))
        assertEquals(1500, readableCitationTextFromScriptResult("\"" + "a".repeat(4000) + "\"")?.length)
    }
}
