package dev.paperreader.app.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaperReaderNavigationTest {
    @Test
    fun `More route owns every secondary branch but not lookalike routes`() {
        assertFalse(isMoreRoute(null))
        assertTrue(isMoreRoute("more"))
        assertTrue(isMoreRoute("more/appearance"))
        assertTrue(isMoreRoute("more/collections"))
        assertTrue(isMoreRoute("more/reading-imports"))
        assertTrue(isMoreRoute("more/updates"))
        assertTrue(isMoreRoute("more/data-backup"))
        assertTrue(isMoreRoute("more/sources"))
        assertTrue(isMoreRoute("more/marketplace"))
        assertFalse(isMoreRoute("moreful"))
        assertFalse(isMoreRoute("history"))
    }

    @Test
    fun `primary navigation is reserved for root destinations`() {
        assertTrue(shouldShowPrimaryNavigation(null))
        assertTrue(shouldShowPrimaryNavigation("library"))
        assertTrue(shouldShowPrimaryNavigation("more"))
        assertFalse(shouldShowPrimaryNavigation("detail/{workId}"))
        assertFalse(shouldShowPrimaryNavigation("more/appearance"))
        assertFalse(shouldShowPrimaryNavigation("more/sources"))
    }

    @Test
    fun `only root tabs count as primary routes for instant switching`() {
        listOf("library", "discover", "updates", "history", "more").forEach { assertTrue(isPrimaryRoute(it)) }
        assertFalse(isPrimaryRoute(null))
        assertFalse(isPrimaryRoute("more/appearance"))
        assertFalse(isPrimaryRoute("detail/{workId}"))
        assertFalse(isPrimaryRoute("read/{workId}?annotationId={annotationId}"))
    }

    @Test
    fun `only a switch between two root tabs skips the transition`() {
        assertTrue(switchesRootTabs("library", "history"))
        assertTrue(switchesRootTabs("more", "library"))
        assertFalse(switchesRootTabs("library", "detail/{workId}"))
        assertFalse(switchesRootTabs("detail/{workId}", "library"))
        assertFalse(switchesRootTabs("more", "more/appearance"))
        assertFalse(switchesRootTabs("more/appearance", "more"))
        assertFalse(switchesRootTabs(null, "library"))
    }
}
