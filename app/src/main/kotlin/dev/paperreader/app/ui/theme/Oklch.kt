package dev.paperreader.app.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

internal fun oklch(lightness: Float, chroma: Float, hueDegrees: Float): Color {
    val hue = Math.toRadians(hueDegrees.toDouble())
    val a = chroma * cos(hue)
    val b = chroma * sin(hue)
    val l = (lightness + 0.3963377774 * a + 0.2158037573 * b).pow(3)
    val m = (lightness - 0.1055613458 * a - 0.0638541728 * b).pow(3)
    val s = (lightness - 0.0894841775 * a - 1.2914855480 * b).pow(3)
    return Color(
        red = encodeSrgb(4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s),
        green = encodeSrgb(-1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s),
        blue = encodeSrgb(-0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s),
    )
}

private fun encodeSrgb(linear: Double): Float {
    val clamped = linear.coerceIn(0.0, 1.0)
    val encoded = if (clamped <= 0.0031308) 12.92 * clamped else 1.055 * clamped.pow(1 / 2.4) - 0.055
    return encoded.toFloat().coerceIn(0f, 1f)
}
