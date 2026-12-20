package dev.paperreader.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.widthIn
import dev.paperreader.app.ui.theme.PaperIcon
import dev.paperreader.app.ui.theme.PaperIconKey
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.app.ui.theme.controlBorder
import dev.paperreader.app.ui.theme.controlFill
import dev.paperreader.app.ui.theme.headingFont
import dev.paperreader.app.ui.theme.outlined
import dev.paperreader.app.ui.theme.PaperThemeTokens
import dev.paperreader.app.ui.theme.primaryForeground

@Composable
fun PaperAppBarTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineSmall.copy(
            fontFamily = PaperTheme.tokens.headingFont,
            fontWeight = if (PaperTheme.tokens.outlined) FontWeight.Bold else FontWeight.SemiBold,
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun PaperPreferenceRow(
    title: String,
    supportingText: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            supportingText?.takeIf(String::isNotBlank)?.let { summary ->
                Text(
                    summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = PaperTheme.tokens.inkMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        PaperIcon(
            PaperIconKey.FORWARD,
            contentDescription = null,
            tint = PaperTheme.tokens.inkMuted,
        )
    }
}

@Composable
fun PaperPrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentDescription: String? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val tokens = PaperTheme.tokens
    PaperButtonFrame(modifier = modifier, enabled = enabled) { buttonModifier, interactionSource ->
        val accessibleButtonModifier = contentDescription?.let { description ->
            buttonModifier.semantics { this.contentDescription = description }
        } ?: buttonModifier
        Button(
            onClick = onClick,
            modifier = accessibleButtonModifier,
            enabled = enabled,
            shape = RoundedCornerShape(tokens.cornerRadius),
            colors = ButtonDefaults.buttonColors(
                containerColor = tokens.primary,
                contentColor = tokens.onPrimary,
                disabledContainerColor = tokens.surfaceMuted,
                disabledContentColor = tokens.inkMuted,
            ),
            border = tokens.controlBorder(),
            elevation = ButtonDefaults.buttonElevation(
                defaultElevation = 0.dp,
                pressedElevation = 0.dp,
                focusedElevation = 0.dp,
                hoveredElevation = 0.dp,
                disabledElevation = 0.dp,
            ),
            interactionSource = interactionSource,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            content = content,
        )
    }
}

@Composable
fun PaperSecondaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentDescription: String? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val tokens = PaperTheme.tokens
    PaperButtonFrame(modifier = modifier, enabled = enabled) { buttonModifier, interactionSource ->
        val accessibleButtonModifier = contentDescription?.let { description ->
            buttonModifier.semantics { this.contentDescription = description }
        } ?: buttonModifier
        OutlinedButton(
            onClick = onClick,
            modifier = accessibleButtonModifier,
            enabled = enabled,
            shape = RoundedCornerShape(tokens.cornerRadius),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = tokens.controlFill,
                contentColor = tokens.ink,
                disabledContainerColor = tokens.surfaceMuted,
                disabledContentColor = tokens.inkMuted,
            ),
            border = tokens.controlBorder(),
            elevation = ButtonDefaults.buttonElevation(
                defaultElevation = 0.dp,
                pressedElevation = 0.dp,
                focusedElevation = 0.dp,
                hoveredElevation = 0.dp,
                disabledElevation = 0.dp,
            ),
            interactionSource = interactionSource,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            content = content,
        )
    }
}

@Composable
fun PaperTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    TextButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        enabled = enabled,
        colors = ButtonDefaults.textButtonColors(
            contentColor = PaperTheme.tokens.ink,
            disabledContentColor = PaperTheme.tokens.inkMuted.copy(alpha = 0.55f),
        ),
        contentPadding = contentPadding,
        content = content,
    )
}

@Composable
private fun PaperButtonFrame(
    modifier: Modifier,
    enabled: Boolean,
    content: @Composable (Modifier, MutableInteractionSource) -> Unit,
) {
    val tokens = PaperTheme.tokens
    val interactionSource = remember { MutableInteractionSource() }
    val baseModifier = Modifier.heightIn(min = 48.dp)
    val buttonModifier = if (!enabled) {
        baseModifier
    } else if (tokens.shadowOffset > 0.dp) {
        val pressed by interactionSource.collectIsPressedAsState()
        val pressedOffset: State<Dp> = animateDpAsState(
            targetValue = if (pressed) tokens.shadowOffset else 0.dp,
            animationSpec = tween(durationMillis = if (pressed) 60 else 140),
            label = "paper button press offset",
        )
        baseModifier.graphicsLayer {
            val px = pressedOffset.value.toPx()
            translationX = px
            translationY = px
        }
    } else {
        val pressed by interactionSource.collectIsPressedAsState()
        val pressedScale by animateFloatAsState(
            targetValue = if (pressed) 0.98f else 1f,
            animationSpec = tween(
                durationMillis = if (pressed) 70 else 150,
                easing = FastOutSlowInEasing,
            ),
            label = "paper button press scale",
        )
        baseModifier.graphicsLayer {
            scaleX = pressedScale
            scaleY = pressedScale
        }
    }
    Box(
        modifier = modifier.paperHardShadow(
            color = if (enabled) tokens.hardShadow else tokens.hardShadow.copy(alpha = 0.25f),
            offset = tokens.shadowOffset,
            cornerRadius = tokens.cornerRadius,
        ),
        propagateMinConstraints = true,
    ) {
        content(buttonModifier, interactionSource)
    }
}

@Composable
fun PaperSurface(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    containerColor: Color = PaperTheme.tokens.surface,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val tokens = PaperTheme.tokens
    val shape = remember(tokens.cornerRadius) { RoundedCornerShape(tokens.cornerRadius) }
    val surfaceModifier = if (onClick == null) {
        Modifier.fillMaxWidth()
    } else {
        val interactionSource = remember { MutableInteractionSource() }
        val pressed by interactionSource.collectIsPressedAsState()
        val motionModifier = if (tokens.shadowOffset > 0.dp) {
            val pressedOffset: State<Dp> = animateDpAsState(
                targetValue = if (pressed) tokens.shadowOffset else 0.dp,
                animationSpec = tween(durationMillis = if (pressed) 60 else 140),
                label = "paper surface press offset",
            )
            Modifier.graphicsLayer {
                val px = pressedOffset.value.toPx()
                translationX = px
                translationY = px
            }
        } else {
            val pressedScale by animateFloatAsState(
                targetValue = if (pressed) 0.988f else 1f,
                animationSpec = tween(
                    durationMillis = if (pressed) 70 else 150,
                    easing = FastOutSlowInEasing,
                ),
                label = "paper surface press scale",
            )
            Modifier.graphicsLayer {
                scaleX = pressedScale
                scaleY = pressedScale
            }
        }
        Modifier
            .fillMaxWidth()
            .then(motionModifier)
            .heightIn(min = 48.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick,
            )
    }
    Box(
        modifier = modifier.paperHardShadow(
            color = tokens.hardShadow,
            offset = tokens.shadowOffset,
            cornerRadius = tokens.cornerRadius,
        ),
    ) {
        Surface(
            modifier = surfaceModifier,
            shape = shape,
            color = containerColor,
            contentColor = tokens.ink,
            border = if (tokens.outlined) BorderStroke(tokens.borderWidth, tokens.border) else BorderStroke(1.dp, tokens.divider),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
        ) {
            Column(
                modifier = Modifier.padding(contentPadding),
                content = content,
            )
        }
    }
}

@Composable
fun PaperStatePanel(
    title: String,
    body: String? = null,
    modifier: Modifier = Modifier,
    icon: PaperIconKey? = null,
    loading: Boolean = false,
    compact: Boolean = false,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val fillViewport = constraints.hasBoundedHeight && !compact
        val contentModifier = if (fillViewport) {
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
        } else {
            Modifier.fillMaxWidth()
        }
        val contentPadding = if (fillViewport) {
            PaddingValues(horizontal = 24.dp, vertical = 32.dp)
        } else if (compact) {
            PaddingValues(horizontal = 12.dp, vertical = 8.dp)
        } else {
            PaddingValues(horizontal = 12.dp, vertical = 16.dp)
        }
        Column(
            modifier = contentModifier.padding(contentPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(
                if (compact) 4.dp else 8.dp,
                Alignment.CenterVertically,
            ),
        ) {
            when {
                loading -> CircularProgressIndicator(
                    modifier = Modifier.size(32.dp),
                    color = PaperTheme.tokens.ink,
                    strokeWidth = 3.dp,
                )
                icon != null -> PaperStateIcon(icon, compact)
            }
            Text(
                text = title,
                modifier = Modifier.widthIn(max = 520.dp),
                style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                color = PaperTheme.tokens.emptyStateAccent,
                textAlign = TextAlign.Center,
            )
            body?.takeIf(String::isNotBlank)?.let { supportingText ->
                Text(
                    text = supportingText,
                    modifier = Modifier.widthIn(max = 560.dp),
                    style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
                    color = PaperTheme.tokens.inkMuted,
                    textAlign = TextAlign.Center,
                )
            }
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(if (compact) 4.dp else 8.dp))
                PaperPrimaryButton(onClick = onAction) { Text(actionLabel) }
            }
            if (secondaryActionLabel != null && onSecondaryAction != null) {
                PaperSecondaryButton(onClick = onSecondaryAction) { Text(secondaryActionLabel) }
            }
        }
    }
}

@Composable
private fun PaperStateIcon(icon: PaperIconKey, compact: Boolean) {
    val tokens = PaperTheme.tokens
    val shape = RoundedCornerShape(tokens.cornerRadius)
    val tileSize = if (compact) 36.dp else 48.dp
    val isError = icon == PaperIconKey.ERROR
    val containerColor = if (isError) {
        tokens.danger.copy(alpha = 0.14f).compositeOver(tokens.surface)
    } else {
        tokens.primaryContainer
    }
    val contentColor = if (isError) tokens.danger else tokens.onPrimaryContainer
    val strokeColor = if (isError && tokens.borderWidth < 2.dp) tokens.danger else tokens.border
    Box(
        modifier = Modifier
            .padding(start = tokens.shadowOffset)
            .paperHardShadow(
                color = tokens.hardShadow,
                offset = tokens.shadowOffset,
                cornerRadius = tokens.cornerRadius,
            ),
    ) {
        Surface(
            modifier = Modifier.size(tileSize),
            shape = shape,
            color = containerColor,
            contentColor = contentColor,
            border = tokens.controlBorder(strokeColor),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
        ) {
            Box(contentAlignment = Alignment.Center) {
                PaperIcon(
                    key = icon,
                    contentDescription = null,
                    modifier = Modifier.size(if (compact) 20.dp else 26.dp),
                    tint = contentColor,
                )
            }
        }
    }
}

private fun Modifier.paperHardShadow(
    color: Color,
    offset: Dp,
    cornerRadius: Dp,
): Modifier = drawBehind {
    val shift = offset.toPx()
    if (shift > 0f) {
        val radius = cornerRadius.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(shift, shift),
            size = Size((size.width - shift).coerceAtLeast(0f), (size.height - shift).coerceAtLeast(0f)),
            cornerRadius = CornerRadius(radius, radius),
        )
    }
}.padding(end = offset, bottom = offset)

internal fun PaperThemeTokens.statusBadgeOutline(accent: Color): Color =
    if (borderWidth >= 2.dp) border else accent.copy(alpha = 0.70f)

@Composable
fun StatusBadge(
    text: String,
    modifier: Modifier = Modifier,
    icon: PaperIconKey? = null,
    color: Color = PaperTheme.tokens.primary,
) {
    val tokens = PaperTheme.tokens
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(tokens.cornerRadius / 2),
        color = color.copy(alpha = 0.18f).compositeOver(tokens.surface),
        contentColor = tokens.ink,
        border = BorderStroke(
            (tokens.borderWidth - 0.5.dp).coerceAtLeast(1.dp),
            tokens.statusBadgeOutline(color),
        ).takeIf { tokens.outlined },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                PaperIcon(icon, contentDescription = null, modifier = Modifier.size(14.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun PaperProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    label: String? = null,
    showPercentage: Boolean = false,
) {
    val tokens = PaperTheme.tokens
    val boundedProgress = progress.coerceIn(0f, 1f)
    val barShape = RoundedCornerShape(tokens.cornerRadius / 2)
    val barBorderColor = tokens.border.copy(alpha = 0.35f)
    if (label != null) {
        Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                PaperLabel(label)
                PaperLabel("${(boundedProgress * 100).toInt()}%", color = tokens.ink)
            }
            LinearProgressIndicator(
                progress = { boundedProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(barShape)
                    .border(1.dp, barBorderColor, barShape),
                color = tokens.primaryForeground,
                trackColor = tokens.surfaceMuted,
                gapSize = 0.dp,
                drawStopIndicator = {},
            )
        }
    } else if (showPercentage) {
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LinearProgressIndicator(
                progress = { boundedProgress },
                modifier = Modifier
                    .weight(1f)
                    .height(8.dp)
                    .clip(barShape)
                    .border(1.dp, barBorderColor, barShape),
                color = tokens.primaryForeground,
                trackColor = tokens.surfaceMuted,
                gapSize = 0.dp,
                drawStopIndicator = {},
            )
            PaperLabel("${(boundedProgress * 100).toInt()}%", color = tokens.ink)
        }
    } else {
        LinearProgressIndicator(
            progress = { boundedProgress },
            modifier = modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(barShape)
                .border(1.dp, barBorderColor, barShape),
            color = tokens.primaryForeground,
            trackColor = tokens.surfaceMuted,
            gapSize = 0.dp,
            drawStopIndicator = {},
        )
    }
}

internal fun UriHandler.openUriSafely(url: String): Boolean = runCatching { openUri(url) }.isSuccess
