package com.jisrstudio.edgearc

import android.view.WindowManager.LayoutParams as WindowParams
import kotlin.math.roundToInt

/** The handle's touch area stays aligned with its window on both sides. */
internal object PanelWindow {
    const val HANDLE_WIDTH = 26f
    const val HANDLE_HEIGHT = 96f

    // The app draws this shade under its controls even if the compositor ignores
    // FLAG_DIM_BEHIND. Android can switch off cross-window blur mid-gesture.
    const val TINT = 0x33102720
    const val SHADE = 0x66102720

    fun configure(params: WindowParams, density: Float, expanded: Boolean, blurEnabled: Boolean) {
        val blur = expanded && blurEnabled
        with(params) {
            // Keep system UI above the overlay. Only the open panel handles Back.
            flags = WindowParams.FLAG_LAYOUT_IN_SCREEN or WindowParams.FLAG_HARDWARE_ACCELERATED or
                WindowParams.FLAG_NOT_TOUCH_MODAL
            flags = flags or if (expanded) {
                WindowParams.FLAG_DIM_BEHIND or WindowParams.FLAG_ALT_FOCUSABLE_IM
            } else WindowParams.FLAG_NOT_FOCUSABLE
            if (blur) flags = flags or WindowParams.FLAG_BLUR_BEHIND
            setBlurBehindRadius(if (blur) (26*density).roundToInt().coerceIn(32, 96) else 0)
            dimAmount = if (expanded) .12f else 0f
        }
    }
}
