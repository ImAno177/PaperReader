package dev.paperreader.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.app.ui.theme.controlBorder
import dev.paperreader.app.ui.theme.controlFill
import dev.paperreader.app.ui.theme.onSelectedFill
import dev.paperreader.app.ui.theme.selectedFill

@Composable
fun PaperFilterChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    role: Role = Role.RadioButton,
) {
    val tokens = PaperTheme.tokens
    val containerColor by animateColorAsState(
        targetValue = if (selected) tokens.selectedFill else tokens.controlFill,
        animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
        label = "paper filter chip fill",
    )
    val contentColor = if (selected) tokens.onSelectedFill else tokens.ink
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .selectable(selected = selected, role = role, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val shape = RoundedCornerShape(tokens.cornerRadius)
        val border = tokens.controlBorder()
        Box(
            modifier = Modifier
                .clip(shape)
                .drawBehind { drawRect(containerColor) }
                .then(if (border != null) Modifier.border(border, shape) else Modifier),
        ) {
            Text(
                text = text,
                color = contentColor,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

fun Modifier.paperTrailingScrollFade(
    listState: LazyListState,
    backgroundColor: Color,
    width: Dp = 32.dp,
): Modifier = drawWithContent {
    drawContent()
    if (listState.canScrollForward) {
        val fadeWidth = width.toPx().coerceAtMost(size.width)
        val startX = (size.width - fadeWidth).coerceAtLeast(0f)
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, backgroundColor),
                startX = startX,
                endX = size.width,
            ),
            topLeft = Offset(startX, 0f),
            size = Size(fadeWidth, size.height),
        )
    }
}
