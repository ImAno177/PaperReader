package dev.paperreader.app.reader

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import androidx.appcompat.widget.AppCompatImageView
import androidx.lifecycle.LifecycleOwner
import dev.paperreader.app.R
import org.json.JSONTokener
import dev.paperreader.app.ui.theme.PaperIconKey
import dev.paperreader.app.ui.theme.PaperIconSet
import dev.paperreader.logic.PaperReaderLogic
import dev.paperreader.logic.reader.ReadablePaperDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_FIGURE_EDGE_PX = 2048
private const val MAX_FIGURE_ZOOM = 6f
private const val DOUBLE_TAP_ZOOM = 2.5f
private const val INTERACTIVE_TAP = "interactive"

internal fun readableFigureAtPointScript(viewX: Float, viewY: Float): String = """
    (function() {
      var viewport = window.visualViewport;
      var scale = (viewport ? viewport.scale : 1) * (window.devicePixelRatio || 1);
      var element = document.elementFromPoint(
        $viewX / scale + (viewport ? viewport.offsetLeft : 0),
        $viewY / scale + (viewport ? viewport.offsetTop : 0)
      );
      if (element && element.tagName === 'IMG') return element.currentSrc || element.src;
      return element && element.closest('a, button, input, select, textarea, summary, label') ? '$INTERACTIVE_TAP' : null;
    })();
""".trimIndent()

internal fun readableTapHitInteractive(result: String?): Boolean = result == "\"$INTERACTIVE_TAP\""

internal fun readableFigureAssetFromScriptResult(result: String?): String? {
    val source = runCatching { JSONTokener(result ?: return null).nextValue() as? String }.getOrNull()
    return source?.let { readableAssetIdFromUri(Uri.parse(it)) }
}

internal fun figureMaxEdgePx(screenLargerEdgePx: Int): Int = screenLargerEdgePx.coerceIn(1, MAX_FIGURE_EDGE_PX)

internal fun figureSampleSize(width: Int, height: Int, maxEdgePx: Int): Int {
    var sample = 1
    while (maxOf(width, height) / sample > maxEdgePx) sample *= 2
    return sample
}

internal fun decodeReadableFigure(bytes: ByteArray, maxEdgePx: Int = MAX_FIGURE_EDGE_PX): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val sample = figureSampleSize(bounds.outWidth, bounds.outHeight, figureMaxEdgePx(maxEdgePx))
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
}

internal suspend fun PaperReaderLogic.loadReadableFigure(
    document: ReadablePaperDocument,
    assetId: String,
    maxEdgePx: Int,
): Bitmap? =
    try {
        withContext(Dispatchers.IO) { readReadablePaperAsset(document, assetId)?.let { decodeReadableFigure(it, maxEdgePx) } }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: OutOfMemoryError) {
        null
    } catch (_: Exception) {
        null
    }

internal fun showReadableFigure(context: Context, figure: Bitmap, icons: PaperIconSet, owner: LifecycleOwner): Dialog {
    val dialog = Dialog(context, android.R.style.Theme_Light_NoTitleBar_Fullscreen)
    val root = FrameLayout(context).apply { setBackgroundColor(Color.WHITE) }
    val figureView = ZoomableFigureView(context).apply {
        setImageBitmap(figure)
        contentDescription = context.getString(R.string.readable_reader_figure)
    }
    root.addView(
        figureView,
        FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
    )
    val size = (48 * context.resources.displayMetrics.density).toInt()
    root.addView(
        ImageButton(context).apply {
            setImageDrawable(icons.drawable(context, PaperIconKey.CLOSE))
            setColorFilter(Color.BLACK)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(230, 255, 255, 255))
            }
            contentDescription = context.getString(R.string.readable_reader_close_figure)
            setOnClickListener { dialog.dismiss() }
        },
        FrameLayout.LayoutParams(size, size, Gravity.TOP or Gravity.END).apply {
            val margin = size / 4
            setMargins(margin, margin * 3, margin, margin)
        },
    )
    dialog.setContentView(root)
    dialog.dismissOnDestroy(owner) {
        figureView.setImageDrawable(null)
        figure.recycle()
    }
    dialog.show()
    return dialog
}

internal fun boundedFigureZoom(target: Float): Float = target.coerceIn(1f, MAX_FIGURE_ZOOM)

internal fun doubleTapZoom(current: Float): Float = if (current > 1.01f) 1f else DOUBLE_TAP_ZOOM

internal fun figureSettleOffset(start: Float, end: Float, viewport: Float): Float = when {
    end - start <= viewport -> (viewport - (end - start)) / 2f - start
    start > 0f -> -start
    end < viewport -> viewport - end
    else -> 0f
}

private class ZoomableFigureView(context: Context) : AppCompatImageView(context) {
    private val transform = Matrix()
    private var fitScale = 1f
    private var zoom = 1f

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                zoomTo(zoom * detector.scaleFactor, detector.focusX, detector.focusY)
                return true
            }
        },
    )

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
                transform.postTranslate(-dx, -dy)
                settle()
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                zoomTo(doubleTapZoom(zoom), e.x, e.y)
                return true
            }
        },
    )

    init {
        scaleType = android.widget.ImageView.ScaleType.MATRIX
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val image = drawable ?: return
        val width = image.intrinsicWidth.toFloat()
        val height = image.intrinsicHeight.toFloat()
        if (width <= 0f || height <= 0f || w == 0 || h == 0) return
        fitScale = minOf(w / width, h / height)
        zoom = 1f
        transform.setScale(fitScale, fitScale)
        transform.postTranslate((w - width * fitScale) / 2f, (h - height * fitScale) / 2f)
        imageMatrix = transform
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        if (!scaleDetector.isInProgress) gestureDetector.onTouchEvent(event)
        return true
    }

    private fun zoomTo(target: Float, focusX: Float, focusY: Float) {
        val bounded = boundedFigureZoom(target)
        transform.postScale(bounded / zoom, bounded / zoom, focusX, focusY)
        zoom = bounded
        settle()
    }

    private fun settle() {
        val image = drawable ?: return
        val rect = RectF(0f, 0f, image.intrinsicWidth.toFloat(), image.intrinsicHeight.toFloat())
        transform.mapRect(rect)
        transform.postTranslate(
            figureSettleOffset(rect.left, rect.right, width.toFloat()),
            figureSettleOffset(rect.top, rect.bottom, height.toFloat()),
        )
        imageMatrix = transform
    }
}
