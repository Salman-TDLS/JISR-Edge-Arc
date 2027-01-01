package com.jisrstudio.edgearc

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

    fun configure(params: WindowParams, expanded: Boolean, blurEnabled: Boolean,
                  shortEdge: Int = 0, blurPercent: Int = 50) {
        // Apply blur directly to the overlay that WindowManager actually displays.
        val behind = if (expanded && blurEnabled) radius(shortEdge, blurPercent) else 0
        with(params) {
            flags = WindowParams.FLAG_LAYOUT_IN_SCREEN or WindowParams.FLAG_HARDWARE_ACCELERATED or
                WindowParams.FLAG_NOT_TOUCH_MODAL
            flags = flags or if (expanded) WindowParams.FLAG_ALT_FOCUSABLE_IM
                else WindowParams.FLAG_NOT_FOCUSABLE
            if (behind > 0) flags = flags or WindowParams.FLAG_BLUR_BEHIND
            setBlurBehindRadius(behind)
            dimAmount = 0f
        }
    }
}
