package com.jisrstudio.edgearc

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.Window
import android.view.WindowManager.LayoutParams as WindowParams
import kotlin.math.roundToInt

internal object PanelWindow {
    // Touch bounds and the visible pull tab are measured in dp from the safe edge.
    const val HANDLE_WIDTH = 34f
    const val HANDLE_HEIGHT = 116f
    const val TAB_WIDTH = 5f
    const val TAB_LENGTH = 80f

    // Half strength preserves the reference radius of 34.4 px per 768 px.
    // Keep the preview continuous even on a small sample. The system takes whole pixels.
    fun scaledRadius(shortEdge: Int, percent: Int) =
        shortEdge.coerceAtLeast(0) * (34.4f / 768f) * (percent.coerceIn(0, 100) / 50f)

    fun radius(shortEdge: Int, percent: Int = 50): Int {
        if (shortEdge <= 0 || percent <= 0) return 0
        return scaledRadius(shortEdge, percent).roundToInt().coerceIn(1, 150)
    }

    // A plain view added to WindowManager has no Window API. Use the platform's
    // floating decor for both modes so switching never adds a second overlay or
    // transfers an in-progress gesture. ArcService alone attaches this decor.
    fun create(view: View): Window {
        val window = requireNotNull(Dialog(view.context, R.style.ArcOverlay).window)
        window.setType(WindowParams.TYPE_APPLICATION_OVERLAY)
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.setDecorFitsSystemWindows(false)
        window.setContentView(view)
        window.decorView.setPadding(0, 0, 0, 0)
        window.decorView.elevation = 0f
        return window
    }

    fun configure(params: WindowParams, expanded: Boolean) {
        with(params) {
            flags = WindowParams.FLAG_LAYOUT_IN_SCREEN or WindowParams.FLAG_HARDWARE_ACCELERATED or
                WindowParams.FLAG_NOT_TOUCH_MODAL
            flags = flags or if (expanded) WindowParams.FLAG_ALT_FOCUSABLE_IM
                else WindowParams.FLAG_NOT_FOCUSABLE
            dimAmount = 0f
        }
    }

    // Intentionally ask the selected API even when Android reports blur unavailable.
    // That report is useful in Appearance but Android decides what gets composited.
    // Both paths use the same radius curve and clear the other method explicitly.
    fun applyBlur(params: WindowParams, expanded: Boolean, windowBlur: Boolean,
                  shortEdge: Int, percent: Int, dismissProgress: Float): Int {
        val px = if (!expanded) 0 else
            (radius(shortEdge, percent) * (1f - dismissProgress.coerceIn(0f, 1f))).roundToInt()
        val behind = if (windowBlur) 0 else px
        params.flags = if (behind > 0) params.flags or WindowParams.FLAG_BLUR_BEHIND
            else params.flags and WindowParams.FLAG_BLUR_BEHIND.inv()
        params.setBlurBehindRadius(behind)
        return if (windowBlur) px else 0
    }
}
