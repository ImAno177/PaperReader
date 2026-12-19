package dev.paperreader.app.ui.theme

import dev.paperreader.app.R
import dev.paperreader.app.reader.readerThemeStyle
import org.junit.Assert.assertEquals
import org.junit.Test

class PaperThemePresetTest {
    @Test
    fun `a stored preset still loads and a missing or unknown one falls back to Warm paper`() {
        assertEquals(PaperThemePreset.NEOBRUTALISM, PaperThemePreset.fromStorageKey("neobrutalism"))
        assertEquals(PaperThemePreset.OCEAN, PaperThemePreset.fromStorageKey("ocean"))
        assertEquals(PaperThemePreset.WARM_PAPER, PaperThemePreset.fromStorageKey(null))
        assertEquals(PaperThemePreset.WARM_PAPER, PaperThemePreset.fromStorageKey("bogus"))
    }

    @Test
    fun `readers use the warm style for Warm paper`() {
        assertEquals(R.style.Theme_PaperReader_PdfReader_WarmPaper, readerThemeStyle(PaperThemePreset.WARM_PAPER))
        assertEquals(R.style.Theme_PaperReader_PdfReader_Neobrutalism, readerThemeStyle(PaperThemePreset.NEOBRUTALISM))
    }

    @Test
    fun `Warm paper keeps its title font for paper titles only`() {
        val tokens = paperThemeTokens(PaperThemePreset.WARM_PAPER, dark = false)
        val warm = tokens.materialTypography(editorialScale = true, serifHeadings = false, titlesOnlyUseTitleFont = true)
        val other = tokens.materialTypography(editorialScale = true, serifHeadings = false)

        assertEquals(tokens.bodyFont, warm.displaySmall.fontFamily)
        assertEquals(tokens.bodyFont, warm.displayLarge.fontFamily)
        assertEquals(tokens.titleFont, other.displaySmall.fontFamily)
    }
}
