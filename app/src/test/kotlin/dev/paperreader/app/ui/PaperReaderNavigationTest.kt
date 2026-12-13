package dev.paperreader.app.ui

import dev.paperreader.app.ui.model.LocalPdfImportUiState
import dev.paperreader.logic.domain.LocalPdfImportFailure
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
    fun `only local PDF states needing user attention open More`() {
        assertFalse(shouldOpenMoreForLocalPdfImport(LocalPdfImportUiState.Idle))
        assertFalse(shouldOpenMoreForLocalPdfImport(LocalPdfImportUiState.Preparing))
        assertTrue(
            shouldOpenMoreForLocalPdfImport(
                LocalPdfImportUiState.Failed(LocalPdfImportFailure.IO_FAILURE),
            ),
        )
    }
}
