package dev.paperreader.app.reader

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReadableFigureViewerTest {
    @Test
    fun zoomStaysInBoundsAndDoubleTapTogglesBetweenFitAndZoomed() {
        assertEquals(1f, boundedFigureZoom(0.2f))
        assertEquals(6f, boundedFigureZoom(40f))
        assertEquals(2.5f, doubleTapZoom(1f))
        assertEquals(1f, doubleTapZoom(2.5f))
    }

    @Test
    fun settlingCentersSmallFiguresAndKeepsLargeOnesAgainstTheEdges() {
        assertEquals(40f, figureSettleOffset(start = 10f, end = 110f, viewport = 200f))
        assertEquals(-30f, figureSettleOffset(start = 30f, end = 330f, viewport = 200f))
        assertEquals(50f, figureSettleOffset(start = -150f, end = 150f, viewport = 200f))
        assertEquals(0f, figureSettleOffset(start = -50f, end = 250f, viewport = 200f))
    }

    @Test
    fun decodesRasterFiguresAndRejectsOtherBytes() {
        val figure = decodeReadableFigure(png(width = 40, height = 20))
        assertEquals(40, figure?.width)
        assertEquals(20, figure?.height)
        assertNull(decodeReadableFigure("<svg xmlns=\"http://www.w3.org/2000/svg\"/>".toByteArray()))
        assertNull(decodeReadableFigure(ByteArray(0)))
    }

    @Test
    fun downsamplesVeryLargeFiguresToABoundedEdge() {
        val figure = decodeReadableFigure(png(width = 9000, height = 10))
        assertTrue((figure?.width ?: Int.MAX_VALUE) <= 4096)
    }

    @Test
    fun onlyLocalReaderAssetsCanOpenAsFigures() {
        val asset = "a".repeat(64)
        assertEquals(asset, readableAssetIdFromUri(Uri.parse(readableLocalAssetUrl(asset))))
        assertNull(readableAssetIdFromUri(Uri.parse("https://example.com/readable/assets/$asset")))
        val localUrl = readableLocalAssetUrl(asset)
        assertEquals(asset, readableFigureAssetFromScriptResult("\"$localUrl\""))
        assertNull(readableFigureAssetFromScriptResult("null"))
        assertNull(readableFigureAssetFromScriptResult("\"https://example.com/x.png\""))
        assertNull(readableFigureAssetFromScriptResult("{\"src\":\"$localUrl\"}"))
        assertNull(readableFigureAssetFromScriptResult(null))
        assertTrue(readableFigureAtPointScript(10f, 20f).contains("elementFromPoint"))
    }

    private fun png(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }
}
