package dev.paperreader.app.ui

import android.app.Activity
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import android.view.Window
import androidx.activity.compose.LocalActivity
import androidx.annotation.RequiresApi
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.FrameRateCategory
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.preferredFrameRate
import androidx.core.view.doOnAttach
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlin.math.roundToInt

private const val TARGET_HZ = 120

@RequiresApi(31)
private fun View.scrollRate(): Float {
    val mode = display?.mode ?: return 0f
    var rate = mode.refreshRate
    for (alternative in mode.alternativeRefreshRates) {
        if (alternative > rate) rate = alternative
    }
    return if (rate.roundToInt() > 60) rate else 0f
}

@Composable
internal fun Modifier.scrollFrameRate(scroll: ScrollableState): Modifier {
    if (Build.VERSION.SDK_INT < 31) return this
    val activity = LocalActivity.current ?: return this
    val view = LocalView.current
    val rate = remember(view, LocalConfiguration.current) { view.scrollRate() }
    if (Build.VERSION.SDK_INT >= 35) {
        return if (rate.roundToInt() == TARGET_HZ) {
            preferredFrameRate(rate)
        } else {
            preferredFrameRate(FrameRateCategory.High)
        }
    }
    if (rate > 0f) ScrollWindowRate(activity.window, rate, scroll)
    return this
}

@Composable
private fun ScrollWindowRate(window: Window, rate: Float, scroll: ScrollableState) {
    if (!scroll.isScrollInProgress) return
    LifecycleResumeEffect(window, rate) {
        val changed = window.requestScrollRate(rate)
        onPauseOrDispose { if (changed) window.releaseScrollRate(rate) }
    }
}

internal fun Activity.preferReaderFrameRate(view: View) {
    if (Build.VERSION.SDK_INT < 31) return
    view.doOnAttach {
        val rate = view.scrollRate()
        if (Build.VERSION.SDK_INT >= 35) {
            view.requestedFrameRate = if (rate.roundToInt() == TARGET_HZ) rate else View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
        } else if (rate > 0f) {
            val listener = ReaderScrollRate(window, view, rate)
            view.addOnAttachStateChangeListener(listener)
            listener.onViewAttachedToWindow(view)
        }
    }
}

private fun Window.requestScrollRate(rate: Float): Boolean {
    val params = attributes
    if (params.preferredDisplayModeId != 0 || params.preferredRefreshRate != 0f) return false
    params.preferredRefreshRate = rate
    attributes = params
    return true
}

private fun Window.releaseScrollRate(rate: Float) {
    val params = attributes
    if (params.preferredRefreshRate != rate) return
    params.preferredRefreshRate = 0f
    attributes = params
}

private class ReaderScrollRate(
    private val window: Window,
    private val view: View,
    private val rate: Float,
) : View.OnAttachStateChangeListener, ViewTreeObserver.OnScrollChangedListener, Runnable {
    private var releaseAt = 0L

    override fun onViewAttachedToWindow(v: View) {
        v.viewTreeObserver.addOnScrollChangedListener(this)
    }

    override fun onViewDetachedFromWindow(v: View) {
        v.viewTreeObserver.removeOnScrollChangedListener(this)
        v.removeCallbacks(this)
        release()
    }

    override fun onScrollChanged() {
        if (releaseAt == 0L) {
            if (!window.requestScrollRate(rate)) return
            view.postDelayed(this, IDLE_MILLIS)
        }
        releaseAt = SystemClock.uptimeMillis() + IDLE_MILLIS
    }

    override fun run() {
        val remaining = releaseAt - SystemClock.uptimeMillis()
        if (remaining > 0) view.postDelayed(this, remaining) else release()
    }

    private fun release() {
        if (releaseAt != 0L) window.releaseScrollRate(rate)
        releaseAt = 0L
    }

    private companion object {
        const val IDLE_MILLIS = 200L
    }
}
