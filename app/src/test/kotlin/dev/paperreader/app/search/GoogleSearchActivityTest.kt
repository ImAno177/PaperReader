package dev.paperreader.app.search

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class GoogleSearchActivityTest {
    @Test
    fun `navigation allowlist accepts only google https`() {
        assertTrue("https://www.google.com/search?q=paper".isAllowedGoogleNavigation())
        assertFalse("http://www.google.com/search?q=paper".isAllowedGoogleNavigation())
        assertFalse("https://accounts.google.com/".isAllowedGoogleNavigation())
        assertFalse("https://google.com@attacker.example/".isAllowedGoogleNavigation())
        assertFalse("https://attacker.example/google.com".isAllowedGoogleNavigation())
    }

    @Test
    fun `resource allowlist accepts google static assets but not ads`() {
        assertTrue("https://www.gstatic.com/images/branding.png".isAllowedGoogleResource())
        assertTrue("https://encrypted-tbn0.gstatic.com/image?q=1".isAllowedGoogleResource())
        assertFalse("https://googleadservices.com/pagead".isAllowedGoogleResource())
        assertFalse("https://doubleclick.net/track".isAllowedGoogleResource())
    }

    @Test
    fun `arxiv handoff accepts paper routes only`() {
        assertEquals("https://arxiv.org/abs/1706.03762", "https://arxiv.org/abs/1706.03762".arxivResultUrlOrNull())
        assertNotNull("https://arxiv.org/pdf/1706.03762v7.pdf".arxivResultUrlOrNull())
        assertNull("https://arxiv.org/list/cs.AI/recent".arxivResultUrlOrNull())
        assertNull("https://arxiv.org/abs/not-an-id".arxivResultUrlOrNull())
        assertNull("https://arxiv.org/abs/1706.03762?download=1".arxivResultUrlOrNull())
        assertNull("https://arxiv.org@evil.example/abs/1706.03762".arxivResultUrlOrNull())
        assertNull("https://evil.example/abs/1706.03762".arxivResultUrlOrNull())
    }

    @Test
    fun `google result redirect is canonicalized before native handoff`() {
        assertTrue(
            "https://www.google.com/url?q=https%3A%2F%2Farxiv.org%2Fpdf%2F1706.03762v7.pdf&sa=U"
                .arxivResultUrlOrNull() == "https://arxiv.org/abs/1706.03762v7",
        )
        assertFalse(
            "https://www.google.com/url?q=https%3A%2F%2Fevil.example%2Fabs%2F1706.03762"
                .arxivResultUrlOrNull() != null,
        )
        assertFalse("https://www.google.com/url?q=%E0%A4%A".arxivResultUrlOrNull() != null)
    }
}
