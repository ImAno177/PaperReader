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
    fun `only the built-in Warm paper preset sets large figures in the body font`() {
        val warm = paperThemeTokens(PaperThemePreset.WARM_PAPER, dark = false)
        val neo = paperThemeTokens(PaperThemePreset.NEOBRUTALISM, dark = false)

        assertEquals(warm.bodyFont, warm.presetTypography(PaperThemePreset.WARM_PAPER, builtIn = true).displaySmall.fontFamily)
        assertEquals(warm.bodyFont, warm.presetTypography(PaperThemePreset.WARM_PAPER, builtIn = true).displayLarge.fontFamily)
        assertEquals(neo.titleFont, neo.presetTypography(PaperThemePreset.NEOBRUTALISM, builtIn = true).displaySmall.fontFamily)
        assertEquals(warm.titleFont, warm.presetTypography(PaperThemePreset.WARM_PAPER, builtIn = false).displaySmall.fontFamily)
    }
}
