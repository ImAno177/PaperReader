package dev.paperreader.app.reader

import android.content.Context
import android.graphics.Rect
import android.util.AttributeSet
import android.view.ActionMode
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.webkit.WebView
import dev.paperreader.app.R
import dev.paperreader.logic.domain.Annotation
import java.util.function.DoubleConsumer
import kotlin.math.roundToInt
import kotlin.math.abs
import org.json.JSONObject

internal class ReadablePaperWebView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : WebView(context, attrs) {
    var onProgressionChanged: DoubleConsumer? = null
    var onReaderScroll: ((scrollingTowardTop: Boolean) -> Unit)? = null
    var onReaderInteraction: (() -> Unit)? = null
    var onHighlightSelectionRequested: (() -> Unit)? = null
    var onShareQuoteRequested: (() -> Unit)? = null
    private var appCommandSerial = 0
    private var appCommandTimeout: Runnable? = null
    private var loadSerial = 0L
    var lastTapX = 0f
        private set
    var lastTapY = 0f
        private set
    private var touchDownX = 0f
    private var touchDownY = 0f
    private var lastTouchY = 0f
    private var userScrollGestureStarted = false
    private var lastTapPageDirection = 0
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    override fun onScrollChanged(left: Int, top: Int, oldLeft: Int, oldTop: Int) {
        super.onScrollChanged(left, top, oldLeft, oldTop)
        onProgressionChanged?.accept(currentProgression())
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchDownX = event.x
                touchDownY = event.y
                lastTouchY = event.y
                userScrollGestureStarted = false
            }
            MotionEvent.ACTION_MOVE -> {
                val deltaFromDownY = event.y - touchDownY
                val deltaFromDownX = event.x - touchDownX
                if (
                    !userScrollGestureStarted &&
                    abs(deltaFromDownY) > touchSlop &&
                    abs(deltaFromDownY) >= abs(deltaFromDownX)
                ) {
                    userScrollGestureStarted = true
                }
                if (userScrollGestureStarted) {
                    val deltaY = event.y - lastTouchY
                    if (abs(deltaY) >= SCROLL_DIRECTION_THRESHOLD_PX) {
                        onReaderScroll?.invoke(deltaY > 0f)
                        lastTouchY = event.y
                    }
                }
            }
            MotionEvent.ACTION_UP -> {
                if (
                    !userScrollGestureStarted &&
                    abs(event.x - touchDownX) <= touchSlop &&
                    abs(event.y - touchDownY) <= touchSlop
                ) {
                    lastTapX = event.x
                    lastTapY = event.y
                    lastTapPageDirection = when {
                        event.eventTime - event.downTime >= ViewConfiguration.getLongPressTimeout() -> 0
                        event.x < width * TAP_EDGE_FRACTION -> -1
                        event.x > width * (1 - TAP_EDGE_FRACTION) -> 1
                        else -> 0
                    }
                    onReaderInteraction?.invoke()
                }
                userScrollGestureStarted = false
            }
            MotionEvent.ACTION_CANCEL -> {
                userScrollGestureStarted = false
            }
        }
        return super.onTouchEvent(event)
    }

    override fun startActionMode(callback: ActionMode.Callback): ActionMode? =
        super.startActionMode(HighlightSelectionActionModeCallback(callback))

    override fun startActionMode(callback: ActionMode.Callback, type: Int): ActionMode? =
        super.startActionMode(HighlightSelectionActionModeCallback(callback), type)

    fun currentProgression(): Double {
        val maximumScroll = (computeVerticalScrollRange() - height).coerceAtLeast(0)
        if (maximumScroll <= 0) return 0.0
        return (scrollY / maximumScroll.toDouble()).coerceIn(0.0, 1.0)
    }

    fun turnPageWithVolumeKey(keyCode: Int): Boolean {
        val direction = when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_DOWN -> 1
            KeyEvent.KEYCODE_VOLUME_UP -> -1
            else -> return false
        }
        if (!ReadablePaperLayoutPreferences(context).volumeKeysTurnPages()) return false
        turnPage(direction)
        return true
    }

    private fun turnPageAtTap(direction: Int): Boolean {
        if (direction == 0 || !ReadablePaperLayoutPreferences(context).tapEdgesTurnPages()) return false
        turnPage(direction)
        return true
    }

    private fun turnPage(direction: Int) {
        val maximumScroll = (computeVerticalScrollRange() - height).coerceAtLeast(0)
        val step = (height * PAGE_TURN_FRACTION).roundToInt()
        scrollTo(0, (scrollY + direction * step).coerceIn(0, maximumScroll))
    }

    fun scrollToPercent(percent: Int) {
        val maximumScroll = (computeVerticalScrollRange() - height).coerceAtLeast(0)
        val target = if (percent <= 0) 0 else (maximumScroll * percent / 100.0).toInt() + 1
        scrollTo(0, target.coerceAtMost(maximumScroll))
    }

    fun restoreProgression(progression: Double) {
        val bounded = progression.coerceIn(0.0, 1.0)
        post {
            val maximumScroll = (computeVerticalScrollRange() - height).coerceAtLeast(0)
            scrollTo(0, (maximumScroll * bounded).roundToInt())
        }
    }

    fun stepSection(anchors: List<String>, forward: Boolean, onResult: (Boolean) -> Unit) {
        runAppOwnedCommand(readableSectionStepScript(anchors, forward)) { result ->
            onResult(result == "true")
        }
    }

    fun readAloudBlocks(afterId: String?, equationLabel: String, onResult: (String?) -> Unit) {
        runAppOwnedCommand(readableReadAloudBatchScript(afterId, equationLabel), onResult)
    }

    fun scrollToReadAloudBlock(blockId: String) {
        runAppOwnedCommand(readableReadAloudScrollScript(blockId)) {}
    }

    fun clearReadAloudMark() {
        runAppOwnedCommand(readableReadAloudClearScript()) {}
    }

    fun listFigures(onResult: (List<ReadableFigureEntry>) -> Unit) {
        runAppOwnedCommand(readableFigureListScript()) { result ->
            onResult(readableFigureEntriesFromScriptResult(result))
        }
    }

    fun readCitation(anchor: String, onResult: (String?) -> Unit) {
        runAppOwnedCommand(readableCitationTextScript(anchor)) { result ->
            onResult(readableCitationTextFromScriptResult(result))
        }
    }

    fun scrollToDocumentAnchor(anchor: String, onResult: (Boolean) -> Unit) {
        runAppOwnedCommand(readableSectionNavigationScript(anchor)) { result ->
            onResult(result == "true")
        }
    }

    internal fun applyLayout(layout: ReadablePaperLayout, onResult: (Boolean) -> Unit) {
        runAppOwnedCommand(readableLayoutUpdateScript(layout)) { result ->
            onResult(result == "true")
        }
    }

    internal fun captureTextSelection(forSharing: Boolean = false, onResult: (ReadableSelectionResult) -> Unit) {
        runAppOwnedCommand(readableSelectionCaptureScript(forSharing)) { raw ->
            onResult(parseReadableSelection(raw))
        }
    }

    override fun loadDataWithBaseURL(
        baseUrl: String?,
        data: String,
        mimeType: String?,
        encoding: String?,
        historyUrl: String?,
    ) {
        loadSerial += 1
        super.loadDataWithBaseURL(baseUrl, data, mimeType, encoding, historyUrl)
    }

    fun afterFirstRender(onRendered: () -> Unit) {
        val load = loadSerial
        postVisualStateCallback(load, object : WebView.VisualStateCallback() {
            override fun onComplete(requestId: Long) {
                if (requestId == loadSerial) onRendered()
            }
        })
    }

    fun applyAnnotations(annotations: List<Annotation>, onResult: (Int) -> Unit = {}) {
        runAppOwnedCommand(readableAnnotationRenderScript(annotations)) { raw ->
            onResult(raw?.toIntOrNull() ?: 0)
        }
    }

    fun scrollToAnnotation(id: String, onResult: (Boolean) -> Unit) {
        runAppOwnedCommand(readableAnnotationNavigationScript(id)) { raw -> onResult(raw == "true") }
    }

    fun clearTextSelection() {
        runAppOwnedCommand(
            "(() => { const selection = window.getSelection(); " +
                "if (selection) selection.removeAllRanges(); return true; })()",
        ) {}
    }

    fun cancelAppOwnedCommand() {
        appCommandSerial += 1
        appCommandTimeout?.let(::removeCallbacks)
        appCommandTimeout = null
        settings.javaScriptEnabled = false
    }

    fun resolveLastTap(allowPageTurn: Boolean, onFigureOrChrome: (String?) -> Unit): Boolean {
        if (appCommandTimeout != null) return false
        val direction = if (allowPageTurn) lastTapPageDirection else 0
        runAppOwnedCommand(readableFigureAtPointScript(lastTapX, lastTapY)) { result ->
            if (result != PAGE_TURN_ALLOWED || !turnPageAtTap(direction)) {
                onFigureOrChrome(readableFigureAssetFromScriptResult(result))
            }
        }
        return true
    }

    private fun runAppOwnedCommand(script: String, onResult: (String?) -> Unit) {
        cancelAppOwnedCommand()
        val serial = ++appCommandSerial
        settings.javaScriptEnabled = true
        val timeout = Runnable { finishAppOwnedCommand(serial, null, onResult) }
        appCommandTimeout = timeout
        postDelayed(timeout, APP_COMMAND_TIMEOUT_MILLIS)
        evaluateJavascript(script) { result -> finishAppOwnedCommand(serial, result, onResult) }
    }

    private fun finishAppOwnedCommand(serial: Int, result: String?, onResult: (String?) -> Unit) {
        if (serial != appCommandSerial) return
        appCommandTimeout?.let(::removeCallbacks)
        appCommandTimeout = null
        appCommandSerial += 1
        settings.javaScriptEnabled = false
        onResult(result)
    }

    private inner class HighlightSelectionActionModeCallback(
        private val delegate: ActionMode.Callback,
    ) : ActionMode.Callback2() {
        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
            val created = delegate.onCreateActionMode(mode, menu)
            if (
                created &&
                onHighlightSelectionRequested != null &&
                menu.findItem(HIGHLIGHT_SELECTION_ACTION_ID) == null
            ) {
                menu.add(
                    Menu.NONE,
                    HIGHLIGHT_SELECTION_ACTION_ID,
                    HIGHLIGHT_SELECTION_ACTION_ORDER,
                    context.getString(R.string.readable_reader_context_highlight),
                ).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
            }
            if (created && onShareQuoteRequested != null && menu.findItem(SHARE_QUOTE_ACTION_ID) == null) {
                menu.add(
                    Menu.NONE,
                    SHARE_QUOTE_ACTION_ID,
                    SHARE_QUOTE_ACTION_ORDER,
                    context.getString(R.string.readable_reader_context_share_quote),
                ).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
            }
            return created
        }

        override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean =
            delegate.onPrepareActionMode(mode, menu)

        override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
            if (item.itemId == HIGHLIGHT_SELECTION_ACTION_ID) {
                onHighlightSelectionRequested?.invoke()
                return true
            }
            if (item.itemId == SHARE_QUOTE_ACTION_ID) {
                onShareQuoteRequested?.invoke()
                return true
            }
            return delegate.onActionItemClicked(mode, item)
        }

        override fun onDestroyActionMode(mode: ActionMode) = delegate.onDestroyActionMode(mode)

        override fun onGetContentRect(mode: ActionMode, view: View, outRect: Rect) {
            val positioned = delegate as? ActionMode.Callback2
            if (positioned != null) {
                positioned.onGetContentRect(mode, view, outRect)
            } else {
                super.onGetContentRect(mode, view, outRect)
            }
        }
    }

    companion object {
        private const val APP_COMMAND_TIMEOUT_MILLIS = 1_500L
        private const val SCROLL_DIRECTION_THRESHOLD_PX = 8
        private const val HIGHLIGHT_SELECTION_ACTION_ID = 0x50525801
        private const val HIGHLIGHT_SELECTION_ACTION_ORDER = 0
        private const val SHARE_QUOTE_ACTION_ID = 0x50525802
        private const val SHARE_QUOTE_ACTION_ORDER = 1
    }
}

private fun parseReadableSelection(raw: String?): ReadableSelectionResult {
    val json = runCatching { raw?.let(::JSONObject) }.getOrNull()
        ?: return ReadableSelectionResult.Unavailable(ReadableSelectionFailure.INVALID)
    return when (json.optString("status")) {
        "ready" -> runCatching {
            val parts = json.getJSONArray("parts")
            ReadableSelectionResult.Ready(
                parts = List(parts.length()) { index ->
                    val part = parts.getJSONObject(index)
                    ReadableTextSelection(
                        blockId = part.getString("blockId"),
                        startOffset = part.getInt("startOffset"),
                        endOffset = part.getInt("endOffset"),
                        quotePrefix = part.getString("quotePrefix"),
                        quoteExact = part.getString("quoteExact"),
                        quoteSuffix = part.getString("quoteSuffix"),
                    )
                },
                quote = json.optString("quote"),
            )
        }.getOrElse { ReadableSelectionResult.Unavailable(ReadableSelectionFailure.INVALID) }
        "empty" -> ReadableSelectionResult.Unavailable(ReadableSelectionFailure.EMPTY)
        "too_long" -> ReadableSelectionResult.Unavailable(ReadableSelectionFailure.TOO_LONG)
        else -> ReadableSelectionResult.Unavailable(ReadableSelectionFailure.INVALID)
    }
}

private const val PAGE_TURN_FRACTION = 0.9
private const val TAP_EDGE_FRACTION = 0.25f
private const val PAGE_TURN_ALLOWED = "true"
