package dev.paperreader.app.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfPageLayoutTest {
    @Test
    fun pagesPairFromTheFirstPageAndTheLeftPageAnchorsTheSpread() {
        assertEquals(0, spreadLeftPage(0))
        assertEquals(0, spreadLeftPage(1))
        assertEquals(2, spreadLeftPage(2))
        assertEquals(2, spreadLeftPage(3))
        assertEquals(0, spreadIndexForPage(0))
        assertEquals(0, spreadIndexForPage(1))
        assertEquals(1, spreadIndexForPage(2))
        assertEquals(1, spreadIndexForPage(3))
    }

    @Test
    fun evenPageCountHasNoHalfEmptySpread() {
        assertEquals(3, spreadCount(6))
        assertEquals(0..1, spreadPageRange(0, 6))
        assertEquals(4..5, spreadPageRange(2, 6))
    }

    @Test
    fun oddPageCountLeavesTheLastSpreadWithOnePage() {
        assertEquals(3, spreadCount(5))
        assertEquals(4..4, spreadPageRange(2, 5))
        assertEquals(1, spreadPageRange(2, 5).count())
    }

    @Test
    fun emptyDocumentHasNoSpreads() {
        assertEquals(0, spreadCount(0))
        assertTrue(spreadPageRange(0, 0).isEmpty())
    }

    @Test
    fun spreadIndexPastTheEndHasNoPages() {
        assertTrue(spreadPageRange(3, 5).isEmpty())
    }

    @Test
    fun layoutAnchorsToTheLeftPageOnlyInTwoPageMode() {
        assertEquals(3, anchorPageForLayout(3, PdfPageLayout.SINGLE_PAGE))
        assertEquals(2, anchorPageForLayout(3, PdfPageLayout.TWO_PAGES))
        assertEquals(4, anchorPageForLayout(4, PdfPageLayout.TWO_PAGES))
    }

    @Test
    fun wideWindowStartsAt840Dp() {
        assertFalse(isWideReaderWidth(839))
        assertTrue(isWideReaderWidth(840))
        assertTrue(isWideReaderWidth(1280))
    }

    @Test
    fun unknownStorageKeyFallsBackToSinglePage() {
        assertEquals(PdfPageLayout.TWO_PAGES, PdfPageLayout.fromStorageKey("two_pages"))
        assertEquals(PdfPageLayout.SINGLE_PAGE, PdfPageLayout.fromStorageKey("garbage"))
        assertEquals(PdfPageLayout.SINGLE_PAGE, PdfPageLayout.fromStorageKey(null))
    }
}
