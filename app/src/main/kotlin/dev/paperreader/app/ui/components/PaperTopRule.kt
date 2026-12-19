package dev.paperreader.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.app.ui.theme.ruleColor
import dev.paperreader.app.ui.theme.ruleWidth

@Composable
fun Modifier.paperTopRule(): Modifier {
    val color = PaperTheme.tokens.ruleColor
    val width = PaperTheme.tokens.ruleWidth
    return drawWithContent {
        drawContent()
        val stroke = width.toPx()
        drawRect(color, size = Size(size.width, stroke))
    }
}

@Composable
fun Modifier.paperEndRule(): Modifier {
    val color = PaperTheme.tokens.ruleColor
    val width = PaperTheme.tokens.ruleWidth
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
