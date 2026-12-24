package dev.paperreader.logic.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfUrlTest {
    @Test
    fun `only https urls with a host and no user info count as safe pdf urls`() {
        assertTrue("https://example.org/paper.pdf".isSafeHttpsPdfUrl())
        assertTrue("HTTPS://Example.org/paper.pdf".isSafeHttpsPdfUrl())
        assertFalse("http://example.org/paper.pdf".isSafeHttpsPdfUrl())
        assertFalse("https://user:secret@example.org/paper.pdf".isSafeHttpsPdfUrl())
        assertFalse("https://".isSafeHttpsPdfUrl())
        assertFalse("javascript:alert(1)".isSafeHttpsPdfUrl())
        assertFalse("file:///data/user/0/paper.pdf".isSafeHttpsPdfUrl())
        assertFalse("https://exa mple.org/paper.pdf".isSafeHttpsPdfUrl())
        assertFalse("".isSafeHttpsPdfUrl())
        assertFalse(null.isSafeHttpsPdfUrl())
    }
}
