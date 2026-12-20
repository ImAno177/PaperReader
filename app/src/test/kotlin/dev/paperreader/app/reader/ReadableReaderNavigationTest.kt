package dev.paperreader.app.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadableReaderNavigationTest {
    @Test
    fun `only bibliography anchors offer a return to reading`() {
        assertTrue(isBibliographyAnchor("bib.bib13"))
        assertTrue(isBibliographyAnchor("BIB.bib7"))
        assertFalse(isBibliographyAnchor("S3.SS2"))
        assertFalse(isBibliographyAnchor("bib.bad/path"))
        assertFalse(isBibliographyAnchor("bib."))
        assertFalse(isBibliographyAnchor(null))
    }

    @Test
    fun `citation target must stay inside the local renderer`() {
        assertTrue(bibliographyAnchorFromCitationTarget("paperreader-citation://anchor/bib.bib12") == "bib.bib12")
        assertTrue(bibliographyAnchorFromCitationTarget("paperreader-citation://anchor/S3.SS2") == null)
        assertTrue(bibliographyAnchorFromCitationTarget("paperreader-citation://anchor/bib.bad/path") == null)
        assertTrue(bibliographyAnchorFromCitationTarget("https://example.org/document.html#bib.bib12") == null)
        assertTrue(bibliographyAnchorFromCitationTarget("javascript:alert(1)#bib.bib12") == null)
        assertTrue(
            annotationIdFromReaderTarget("https://appassets.androidplatform.net/annotation/ann-safe") == "ann-safe",
        )
        assertTrue(annotationIdFromReaderTarget("https://example.org/annotation/ann-safe") == null)
        assertTrue(annotationIdFromReaderTarget("https://appassets.androidplatform.net/annotation/ann-safe?q=1") == null)
    }

    @Test
    fun `in-page anchor targets parse only the bounded app-owned route`() {
        assertEquals("S3.F2", inPageAnchorFromReaderTarget("paperreader-anchor://anchor/S3.F2"))
        assertEquals("S3.E1", inPageAnchorFromReaderTarget("paperreader-anchor://anchor/S3%2EE1"))
        assertEquals("abc:def-1_2", inPageAnchorFromReaderTarget("paperreader-anchor://anchor/abc:def-1_2"))
        assertNull(inPageAnchorFromReaderTarget("paperreader-anchor://anchor/S3%2FF2"))
        assertNull(inPageAnchorFromReaderTarget("paperreader-anchor://anchor/S3%20F2"))
        assertNull(inPageAnchorFromReaderTarget("paperreader-anchor://anchor/S3/F2"))
        assertNull(inPageAnchorFromReaderTarget("paperreader-anchor://anchor/"))
        assertNull(inPageAnchorFromReaderTarget("paperreader-anchor://anchor/${"a".repeat(161)}"))
        assertNull(inPageAnchorFromReaderTarget("paperreader-anchor://anchor/S3.F2?x=1"))
        assertNull(inPageAnchorFromReaderTarget("paperreader-anchor://anchor/S3.F2#x"))
        assertNull(inPageAnchorFromReaderTarget("paperreader-anchor://user@anchor/S3.F2"))
        assertNull(inPageAnchorFromReaderTarget("paperreader-anchor://anchor:8080/S3.F2"))
        assertNull(inPageAnchorFromReaderTarget("paperreader-anchor://other/S3.F2"))
        assertNull(inPageAnchorFromReaderTarget("paperreader-citation://anchor/S3.F2"))
        assertNull(inPageAnchorFromReaderTarget("paperreader-anchor:S3.F2"))
        assertNull(inPageAnchorFromReaderTarget("https://example.org/document.html#S3.F2"))
        assertNull(inPageAnchorFromReaderTarget("javascript:alert(1)#S3.F2"))
        assertNull(inPageAnchorFromReaderTarget("not a uri"))
        assertNull(inPageAnchorFromReaderTarget(null))
    }
}
