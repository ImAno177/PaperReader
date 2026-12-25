package dev.paperreader.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.app.ui.theme.controlBorder
import dev.paperreader.app.ui.theme.controlFill
import dev.paperreader.app.ui.theme.onSelectedFill
import dev.paperreader.app.ui.theme.outlined
import dev.paperreader.app.ui.theme.selectedFill

@Immutable
data class PaperSegmentOption<T>(
    val value: T,
    val label: String,
)

@Composable
fun <T> PaperSegmentedControl(
    options: List<PaperSegmentOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = PaperTheme.tokens
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(tokens.cornerRadius),
        color = tokens.controlFill,
        contentColor = tokens.ink,
        border = tokens.controlBorder(),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .selectableGroup(),
        ) {
            options.forEachIndexed { index, option ->
                if (index > 0 && tokens.outlined) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(1.dp)
                            .background(tokens.border.copy(alpha = 0.45f)),
                    )
                }
                val isSelected = option.value == selected
                val segmentFill by animateColorAsState(
                    targetValue = if (isSelected) tokens.selectedFill else Color.Transparent,
                    animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
                    label = "paper segmented control fill",
                )
                val segmentContentColor by animateColorAsState(
                    targetValue = if (isSelected) tokens.onSelectedFill else tokens.ink,
                    animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
                    label = "paper segmented control text",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .heightIn(min = 48.dp)
                        .drawBehind { drawRect(segmentFill) }
                        .selectable(
                            selected = isSelected,
                            role = Role.RadioButton,
                            onClick = { if (!isSelected) onSelect(option.value) },
                        )
                        .padding(horizontal = 6.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = option.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = { segmentContentColor },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
