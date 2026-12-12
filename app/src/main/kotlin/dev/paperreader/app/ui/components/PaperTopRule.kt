package dev.paperreader.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import dev.paperreader.app.ui.theme.PaperTheme

@Composable
fun Modifier.paperTopRule(): Modifier {
    val color = PaperTheme.tokens.border
    val width = PaperTheme.tokens.borderWidth
    return drawWithContent {
        drawContent()
        val stroke = width.toPx()
        drawRect(color, size = Size(size.width, stroke))
    }
}

@Composable
fun Modifier.paperEndRule(): Modifier {
    val color = PaperTheme.tokens.border
    val width = PaperTheme.tokens.borderWidth
    return drawWithContent {
        drawContent()
        val stroke = width.toPx()
        drawRect(
            color = color,
            topLeft = Offset((size.width - stroke).coerceAtLeast(0f), 0f),
            size = Size(stroke, size.height),
        )
    }
}

@Composable
fun Modifier.paperBottomRule(alpha: Float = 1f): Modifier {
    val color = PaperTheme.tokens.border
    val width = PaperTheme.tokens.borderWidth
    return drawWithContent {
        drawContent()
        if (alpha > 0.01f) {
            val stroke = width.toPx()
            drawRect(
                color = color.copy(alpha = alpha.coerceIn(0f, 1f)),
                topLeft = Offset(0f, (size.height - stroke).coerceAtLeast(0f)),
                size = Size(size.width, stroke),
            )
        }
    }
}
