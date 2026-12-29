package dev.paperreader.app.ui.screen

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.app.ui.theme.ruleColor
import dev.paperreader.app.ui.theme.ruleWidth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun topBarColors() = TopAppBarDefaults.topAppBarColors(
    containerColor = PaperTheme.tokens.canvas,
    scrolledContainerColor = PaperTheme.tokens.surface,
    titleContentColor = PaperTheme.tokens.ink,
    navigationIconContentColor = PaperTheme.tokens.ink,
    actionIconContentColor = PaperTheme.tokens.ink,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Modifier.paperScrolledHeaderRule(scrollBehavior: TopAppBarScrollBehavior): Modifier {
    val color = PaperTheme.tokens.ruleColor
    val width = PaperTheme.tokens.ruleWidth
    val ruleAlpha = remember(scrollBehavior) {
        derivedStateOf { (scrollBehavior.state.overlappedFraction * 4f).coerceIn(0f, 1f) }
    }
    return drawWithContent {
        drawContent()
        val alpha = ruleAlpha.value
        if (alpha > 0.01f) {
            val stroke = width.toPx()
            drawRect(
                color = color.copy(alpha = alpha),
                topLeft = Offset(0f, (size.height - stroke).coerceAtLeast(0f)),
                size = Size(size.width, stroke),
            )
        }
    }
}
