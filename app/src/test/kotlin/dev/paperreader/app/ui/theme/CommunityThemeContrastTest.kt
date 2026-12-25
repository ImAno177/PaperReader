package dev.paperreader.app.ui.theme

import androidx.compose.ui.unit.dp
import dev.paperreader.extensions.api.CommunityTheme
import dev.paperreader.extensions.api.ThemeDecoration
import dev.paperreader.extensions.api.ThemeFontFamily
import dev.paperreader.extensions.api.ThemePalette
import dev.paperreader.extensions.api.ThemeSemanticIcon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommunityThemeContrastTest {
    @Test
    fun `host rejects unreadable community palette roles`() {
        val failures = palette(foreground = BLACK, background = BLACK).accessibilityContrastFailures()

        assertTrue(failures.contains("ink/canvas"))
        assertTrue(failures.contains("onPrimary/primary"))
        assertTrue(failures.contains("danger/surface"))
    }

    @Test
    fun `host accepts community palette roles that meet normal-text AA`() {
        assertTrue(palette(foreground = BLACK, background = WHITE).accessibilityContrastFailures().isEmpty())
    }

    @Test
    fun `zero width community theme keeps its own controls and heading font`() {
        val palette = palette(BLACK, WHITE).copy(primary = BLACK, onPrimary = WHITE, surfaceMuted = 0xffeeeeee.toInt())
        val theme = CommunityTheme(
            requestId = "zero-width",
            themeId = "zero-width",
            displayName = "Zero width",
            lightPalette = palette,
            darkPalette = palette,
            cornerRadiusDp = 8f,
            borderWidthDp = 0f,
            shadowOffsetDp = 0f,
            titleFont = ThemeFontFamily.SYSTEM_SERIF,
            bodyFont = ThemeFontFamily.SYSTEM_SANS,
            labelFont = ThemeFontFamily.SYSTEM_SANS,
            decoration = ThemeDecoration.NONE,
            iconKeys = ThemeSemanticIcon.entries.toSet(),
        )
        val tokens = CommunityPaperTheme("dev.example.theme", theme, PaperIconKey.entries.associateWith { "M0 0" })
            .tokens(dark = false)
        assertEquals(tokens.surface, tokens.controlFill)
        assertEquals(tokens.primaryContainer, tokens.selectedFill)
        assertEquals(tokens.onPrimaryContainer, tokens.onSelectedFill)
        assertEquals(tokens.titleFont, tokens.headingFont)
        assertEquals(1.dp, tokens.controlBorder()?.width)
    }

    private fun palette(foreground: Int, background: Int) = ThemePalette(
        canvas = background,
        surface = background,
        surfaceMuted = background,
        ink = foreground,
        inkMuted = foreground,
        border = foreground,
        primary = background,
        onPrimary = foreground,
        primaryContainer = background,
        onPrimaryContainer = foreground,
        secondary = background,
        onSecondary = foreground,
        secondaryContainer = background,
        onSecondaryContainer = foreground,
        success = foreground,
        warning = foreground,
        danger = foreground,
        emptyStateAccent = foreground,
        selection = foreground,
        hardShadow = foreground,
    )

    private companion object {
        const val BLACK = 0xff000000.toInt()
        const val WHITE = 0xffffffff.toInt()
    }
}
