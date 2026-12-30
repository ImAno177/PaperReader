package dev.paperreader.app.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape

enum class PaperThemePreset(
    val storageKey: String,
) {
    WARM_PAPER("warm-paper"),
    NEOBRUTALISM("neobrutalism"),
    OCEAN("ocean"),
    FOREST("forest"),
    VIOLET("violet"),
    ROSE("rose"),
    SUNSET("sunset"),
    ;

    companion object {
        fun fromStorageKey(value: String?): PaperThemePreset =
            entries.firstOrNull { it.storageKey == value } ?: WARM_PAPER
    }
}

enum class PaperThemeMode(
    val storageKey: String,
) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark"),
    ;

    fun resolveDarkTheme(systemDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemDark
        LIGHT -> false
        DARK -> true
    }

    companion object {
        fun fromStorageKey(value: String?): PaperThemeMode =
            entries.firstOrNull { it.storageKey == value } ?: SYSTEM
    }
}

enum class PaperDecoration {
    NONE,
    DOODLE,
    RETRO_GRID,
}

@Immutable
data class PaperThemeTokens(
    val canvas: Color,
    val surface: Color,
    val surfaceMuted: Color,
    val ink: Color,
    val inkMuted: Color,
    val border: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val onSecondary: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val emptyStateAccent: Color,
    val selection: Color,
    val hardShadow: Color,
    val cornerRadius: Dp,
    val borderWidth: Dp,
    val shadowOffset: Dp,
    val titleFont: FontFamily,
    val bodyFont: FontFamily,
    val labelFont: FontFamily,
    val decoration: PaperDecoration,
    val divider: Color = border,
    val outlined: Boolean = true,
) {
    internal val useInkForSelection = outlined && borderWidth == 0.dp && contrastRatio(primaryContainer, surface) < 3f
}

internal fun paperThemeTokens(preset: PaperThemePreset, dark: Boolean): PaperThemeTokens = when (preset) {
    PaperThemePreset.WARM_PAPER -> warmPaperThemeTokens(dark)
    PaperThemePreset.NEOBRUTALISM -> neobrutalismThemeTokens(dark)
    else -> colorThemeTokens(preset, dark)
}

internal fun PaperThemeTokens.materialScheme(dark: Boolean): ColorScheme = if (dark) {
    darkColorScheme(
        primary = primaryForeground,
        onPrimary = contrastForeground(primaryForeground),
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = secondary,
        onTertiary = onSecondary,
        tertiaryContainer = secondaryContainer,
        onTertiaryContainer = onSecondaryContainer,
        background = canvas,
        onBackground = ink,
        surface = surface,
        onSurface = ink,
        surfaceVariant = surfaceMuted,
        onSurfaceVariant = inkMuted,
        surfaceContainerLowest = surface,
        surfaceContainerLow = surface,
        surfaceContainer = surfaceMuted,
        surfaceContainerHigh = surfaceMuted,
        surfaceContainerHighest = surfaceMuted,
        surfaceDim = canvas,
        surfaceBright = surface,
        outline = border,
        outlineVariant = border.copy(alpha = 0.65f),
        error = danger,
        onError = contrastForeground(danger),
        errorContainer = surfaceMuted,
        onErrorContainer = ink,
        inverseSurface = ink,
        inverseOnSurface = surface,
        inversePrimary = primary,
    )
} else {
    lightColorScheme(
        primary = primaryForeground,
        onPrimary = contrastForeground(primaryForeground),
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = secondary,
        onTertiary = onSecondary,
        tertiaryContainer = secondaryContainer,
        onTertiaryContainer = onSecondaryContainer,
        background = canvas,
        onBackground = ink,
        surface = surface,
        onSurface = ink,
        surfaceVariant = surfaceMuted,
        onSurfaceVariant = inkMuted,
        surfaceContainerLowest = surface,
        surfaceContainerLow = surface,
        surfaceContainer = surfaceMuted,
        surfaceContainerHigh = surfaceMuted,
        surfaceContainerHighest = surfaceMuted,
        surfaceDim = canvas,
        surfaceBright = surface,
        outline = border,
        outlineVariant = border.copy(alpha = 0.65f),
        error = danger,
        onError = contrastForeground(danger),
        errorContainer = surfaceMuted,
        onErrorContainer = ink,
        inverseSurface = ink,
        inverseOnSurface = surface,
        inversePrimary = primary,
    )
}

val PaperThemeTokens.headingFont: FontFamily get() = if (outlined) titleFont else bodyFont

fun PaperThemeTokens.controlBorder(color: Color = border): BorderStroke? =
    if (outlined) BorderStroke(borderWidth.coerceAtLeast(1.dp), color) else null

val PaperThemeTokens.controlFill: Color get() = if (outlined) surface else surfaceMuted

val PaperThemeTokens.selectedFill: Color get() = when {
    useInkForSelection -> ink
    outlined -> primaryContainer
    else -> primary
}

val PaperThemeTokens.onSelectedFill: Color get() = when {
    useInkForSelection -> surface
    outlined -> onPrimaryContainer
    else -> onPrimary
}

val PaperThemeTokens.ruleWidth: Dp get() = if (outlined) borderWidth else 1.dp

val PaperThemeTokens.ruleColor: Color get() = if (outlined) border else divider

val PaperThemeTokens.primaryForeground: Color get() = readableAccent(primary)

val PaperThemeTokens.secondaryForeground: Color get() = readableAccent(secondary)

private fun PaperThemeTokens.readableAccent(accent: Color): Color =
    if (minOf(contrastRatio(accent, surface), contrastRatio(accent, canvas)) >= WCAG_AA_TEXT) accent else ink

internal fun contrastRatio(first: Color, second: Color): Float {
    val lighter = maxOf(first.luminance(), second.luminance())
    val darker = minOf(first.luminance(), second.luminance())
    return (lighter + 0.05f) / (darker + 0.05f)
}

private const val WCAG_AA_TEXT = 4.5f

internal fun contrastForeground(background: Color): Color =
    if (background.luminance() > 0.179f) Color.Black else Color.White

internal fun PaperThemeTokens.materialTypography(
    editorialScale: Boolean,
    serifHeadings: Boolean,
    titlesOnlyUseTitleFont: Boolean = false,
): Typography {
    val base = Typography()
    val displayFont = if (titlesOnlyUseTitleFont) bodyFont else titleFont
    val headingFont = if (serifHeadings) titleFont else bodyFont
    return base.copy(
        displayLarge = base.displayLarge.copy(
            fontFamily = displayFont,
            fontWeight = FontWeight.Bold,
        ),
        displayMedium = base.displayMedium.copy(
            fontFamily = displayFont,
            fontWeight = FontWeight.Bold,
        ),
        displaySmall = base.displaySmall.copy(
            fontFamily = displayFont,
            fontWeight = FontWeight.Bold,
            fontSize = if (editorialScale) 30.sp else 32.sp,
            lineHeight = if (editorialScale) 36.sp else 40.sp,
            letterSpacing = (-0.5).sp,
            fontFeatureSettings = "tnum",
        ),
        headlineLarge = base.headlineLarge.copy(
            fontFamily = headingFont,
            fontWeight = FontWeight.Bold,
        ),
        headlineMedium = base.headlineMedium.copy(
            fontFamily = headingFont,
            fontWeight = FontWeight.Bold,
        ),
        headlineSmall = base.headlineSmall.copy(
            fontFamily = headingFont,
            fontWeight = FontWeight.Bold,
            fontSize = if (editorialScale) 22.sp else 24.sp,
            lineHeight = if (editorialScale) 28.sp else 30.sp,
            letterSpacing = (-0.4).sp,
        ),
        titleLarge = base.titleLarge.copy(
            fontFamily = headingFont,
            fontWeight = FontWeight.Bold,
            fontSize = if (editorialScale) 19.sp else 20.sp,
            lineHeight = if (editorialScale) 25.sp else 26.sp,
            letterSpacing = (-0.25).sp,
        ),
        titleMedium = base.titleMedium.copy(
            fontFamily = bodyFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            lineHeight = 22.sp,
            letterSpacing = (-0.1).sp,
        ),
        titleSmall = base.titleSmall.copy(
            fontFamily = bodyFont,
            fontWeight = FontWeight.SemiBold,
        ),
        bodyLarge = base.bodyLarge.copy(
            fontFamily = bodyFont,
            fontWeight = FontWeight.Medium,
            fontSize = 16.sp,
            lineHeight = 24.sp,
        ),
        bodyMedium = base.bodyMedium.copy(
            fontFamily = bodyFont,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        ),
        bodySmall = base.bodySmall.copy(
            fontFamily = bodyFont,
            fontWeight = FontWeight.Medium,
            fontSize = if (editorialScale) 13.sp else base.bodySmall.fontSize,
            lineHeight = if (editorialScale) 18.sp else base.bodySmall.lineHeight,
        ),
        labelLarge = base.labelLarge.copy(
            fontFamily = bodyFont,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            letterSpacing = 0.1.sp,
            fontFeatureSettings = "tnum",
        ),
        labelMedium = base.labelMedium.copy(
            fontFamily = labelFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            letterSpacing = 0.2.sp,
            fontFeatureSettings = "tnum",
        ),
        labelSmall = base.labelSmall.copy(
            fontFamily = bodyFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            letterSpacing = 0.sp,
        ),
    )
}

private fun PaperThemeTokens.materialShapes(): Shapes = Shapes(
    extraSmall = RoundedCornerShape(cornerRadius / 2),
    small = RoundedCornerShape(cornerRadius),
    medium = RoundedCornerShape(cornerRadius),
    large = RoundedCornerShape(cornerRadius * 1.5f),
    extraLarge = RoundedCornerShape(cornerRadius * 2),
)

val LocalPaperTheme = staticCompositionLocalOf<PaperThemeTokens> {
    error("PaperReaderTheme must be applied before reading PaperTheme.tokens")
}

object PaperTheme {
    val tokens: PaperThemeTokens
        @Composable
        get() = LocalPaperTheme.current
}

internal fun PaperThemeTokens.presetTypography(preset: PaperThemePreset, builtIn: Boolean) =
    materialTypography(
        editorialScale = builtIn &&
            (preset == PaperThemePreset.NEOBRUTALISM || preset == PaperThemePreset.WARM_PAPER),
        serifHeadings = builtIn && preset == PaperThemePreset.NEOBRUTALISM,
        titlesOnlyUseTitleFont = builtIn && preset == PaperThemePreset.WARM_PAPER,
    )

@Composable
fun PaperReaderTheme(
    preset: PaperThemePreset,
    communityTheme: CommunityPaperTheme? = null,
    themeMode: PaperThemeMode = PaperThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val darkTheme = themeMode.resolveDarkTheme(isSystemInDarkTheme())
    val tokens = remember(preset, communityTheme, darkTheme) {
        communityTheme?.tokens(darkTheme) ?: paperThemeTokens(preset, darkTheme)
    }
    val icons = remember(preset, communityTheme) {
        communityTheme?.let { PaperIconSet.community(it.iconPaths) } ?: paperIconSet(preset)
    }
    val colorScheme = remember(tokens, darkTheme) { tokens.materialScheme(darkTheme) }
    val typography = remember(tokens, communityTheme, preset) {
        tokens.presetTypography(preset, builtIn = communityTheme == null)
    }
    val shapes = remember(tokens) { tokens.materialShapes() }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        shapes = shapes,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            LocalPaperTheme provides tokens,
            LocalPaperIcons provides icons,
        ) {
            content()
        }
    }
}
