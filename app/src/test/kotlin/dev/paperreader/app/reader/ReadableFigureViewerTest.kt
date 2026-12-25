package dev.paperreader.app.reader

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.widget.ImageView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import dev.paperreader.app.ui.theme.PaperIconFamily
import dev.paperreader.app.ui.theme.PaperIconSet
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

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
        assertTrue((figure?.width ?: Int.MAX_VALUE) <= 2048)
    }

    @Test
    fun figureSampleSizeKeepsTheLongerEdgeWithinTheTargetSize() {
        assertEquals(1, figureSampleSize(width = 1000, height = 800, maxEdgePx = 2048))
        assertEquals(2, figureSampleSize(width = 4000, height = 3000, maxEdgePx = 2048))
        assertEquals(8, figureSampleSize(width = 9000, height = 10, maxEdgePx = 2048))
        assertEquals(4, figureSampleSize(width = 3000, height = 2000, maxEdgePx = 1000))
    }

    @Test
    fun figureTargetEdgeFollowsTheScreenAndNeverExceedsTwoThousandPixels() {
        assertEquals(1080, figureMaxEdgePx(1080))
        assertEquals(2048, figureMaxEdgePx(4000))
        assertEquals(1, figureMaxEdgePx(0))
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

    @Test
    fun dismissedFiguresReleaseTheirBitmapsAndObservers() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val owner = TestOwner().apply { registry.currentState = Lifecycle.State.RESUMED }
        val baseline = owner.registry.observerCount

        repeat(5) {
            val figure = Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888)
            val dialog = showReadableFigure(activity, figure, PaperIconSet(PaperIconFamily.MATERIAL_SYMBOLS), owner)
            val figureView = (dialog.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup)
                .getChildAt(0) as ImageView
            assertNotNull(figureView.drawable)

            dialog.dismiss()
            ShadowLooper.idleMainLooper()

            assertNull(figureView.drawable)
            assertTrue(figure.isRecycled)
        }

        assertEquals(baseline, owner.registry.observerCount)
    }

    private class TestOwner : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this)
        override val lifecycle get() = registry
    }

    private fun png(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }
}
