package dev.paperreader.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OklchTest {
    @Test
    fun `converts reference OKLCH values to sRGB`() {
        assertEquals(Color.White.toArgb(), oklch(1f, 0f, 0f).toArgb())
        assertEquals(Color.Black.toArgb(), oklch(0f, 0f, 0f).toArgb())
        assertEquals(0xFFFF0000.toInt(), oklch(0.627955f, 0.257683f, 29.2339f).toArgb())
        assertEquals(0xFFFAF6EE.toInt(), oklch(0.975f, 0.012f, 85f).toArgb())
    }

    @Test
    fun `clamps colors outside the sRGB gamut`() {
        val color = oklch(0.7f, 0.4f, 150f)
        listOf(color.red, color.green, color.blue).forEach { assertTrue(it in 0f..1f) }
    }

    @Test
    fun `field tones keep readable labels and container text in both modes`() {
        listOf(false, true).forEach { dark ->
            val canvas = paperThemeTokens(PaperThemePreset.WARM_PAPER, dark).canvas
            listOf(30f, 65f, 110f, 150f, 190f, 215f, 245f, 275f, 300f, 340f).forEach { hue ->
                val tone = fieldTone(hue, dark)
                assertTrue("label $hue dark=$dark", contrastRatio(tone.label, canvas) >= 4.5f)
                assertTrue("container $hue dark=$dark", contrastRatio(tone.onContainer, tone.container) >= 4.5f)
            }
        }
    }
}
