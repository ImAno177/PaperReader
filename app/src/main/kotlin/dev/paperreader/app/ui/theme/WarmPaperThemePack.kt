package dev.paperreader.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.paperreader.app.R

internal fun warmPaperThemeTokens(dark: Boolean): PaperThemeTokens {
    val neutral = if (dark) WarmPaperNeutrals.Dark else WarmPaperNeutrals.Light
    val info = fieldTone(INFO_HUE, dark)
    return PaperThemeTokens(
        canvas = neutral.background,
        surface = neutral.surface,
        surfaceMuted = neutral.raised,
        ink = neutral.ink,
        inkMuted = neutral.muted,
        border = neutral.muted,
        primary = neutral.ink,
        onPrimary = neutral.background,
        primaryContainer = neutral.raised,
        onPrimaryContainer = neutral.ink,
        secondary = info.label,
        onSecondary = neutral.background,
        secondaryContainer = info.container,
        onSecondaryContainer = info.onContainer,
        success = fieldTone(SUCCESS_HUE, dark).label,
        warning = fieldTone(WARNING_HUE, dark).label,
        danger = fieldTone(DANGER_HUE, dark).label,
        emptyStateAccent = neutral.ink,
        selection = fieldTone(HIGHLIGHT_HUE, dark).container,
        hardShadow = Color.Transparent,
        cornerRadius = 14.dp,
        borderWidth = 0.dp,
        shadowOffset = 0.dp,
        titleFont = Fraunces,
        bodyFont = Figtree,
        labelFont = Figtree,
        decoration = PaperDecoration.NONE,
        divider = neutral.line,
        outlined = false,
    )
}

private class WarmPaperNeutrals(
    val background: Color,
    val surface: Color,
    val raised: Color,
    val ink: Color,
    val muted: Color,
    val line: Color,
) {
    companion object {
        val Light = WarmPaperNeutrals(
            background = oklch(0.975f, 0.012f, 85f),
            surface = oklch(0.993f, 0.006f, 85f),
            raised = oklch(0.93f, 0.016f, 80f),
            ink = oklch(0.26f, 0.02f, 55f),
            muted = oklch(0.47f, 0.02f, 60f),
            line = oklch(0.89f, 0.016f, 80f),
        )
        val Dark = WarmPaperNeutrals(
            background = oklch(0.205f, 0.012f, 60f),
            surface = oklch(0.245f, 0.012f, 60f),
            raised = oklch(0.30f, 0.013f, 60f),
            ink = oklch(0.94f, 0.01f, 85f),
            muted = oklch(0.75f, 0.016f, 80f),
            line = oklch(0.34f, 0.012f, 60f),
        )
    }
}

@Immutable
data class FieldTone(
    val container: Color,
    val onContainer: Color,
    val track: Color,
    val label: Color,
)

internal fun fieldTone(hue: Float, dark: Boolean): FieldTone = if (dark) {
    FieldTone(
        container = oklch(0.33f, 0.05f, hue),
        onContainer = oklch(0.91f, 0.06f, hue),
        track = oklch(0.42f, 0.05f, hue),
        label = oklch(0.80f, 0.10f, hue),
    )
} else {
    FieldTone(
        container = oklch(0.90f, 0.06f, hue),
        onContainer = oklch(0.33f, 0.09f, hue),
        track = oklch(0.83f, 0.07f, hue),
        label = oklch(0.48f, 0.12f, hue),
    )
}

private const val INFO_HUE = 245f
private const val SUCCESS_HUE = 150f
private const val WARNING_HUE = 70f
private const val DANGER_HUE = 27f
private const val HIGHLIGHT_HUE = 90f

@OptIn(ExperimentalTextApi::class)
private fun variableFont(resource: Int, weight: Int, vararg extra: FontVariation.Setting) = Font(
    resource,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight), *extra),
)

private val Figtree = FontFamily(
    variableFont(R.font.figtree, 400),
    variableFont(R.font.figtree, 500),
    variableFont(R.font.figtree, 600),
    variableFont(R.font.figtree, 700),
)

@OptIn(ExperimentalTextApi::class)
private val Fraunces = FontFamily(
    variableFont(R.font.fraunces, 500, FontVariation.Setting("opsz", 24f)),
    variableFont(R.font.fraunces, 600, FontVariation.Setting("opsz", 24f)),
    variableFont(R.font.fraunces, 700, FontVariation.Setting("opsz", 24f)),
)
