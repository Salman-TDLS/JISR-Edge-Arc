package com.jisrstudio.edgearc

import android.graphics.Canvas
import android.view.WindowManager.LayoutParams as WindowParams

internal object PanelWindow {
    // Touch bounds and the visible pull tab are measured in dp from the safe edge.
    const val HANDLE_WIDTH = 34f
    const val HANDLE_HEIGHT = 116f
    const val TAB_INSET = 13f
    const val TAB_WIDTH = 6f
    const val TAB_LENGTH = 80f

    // WindowManager takes physical pixels. Let broad shapes show through the blur.
    private const val BLUR_PX = 63

    fun configure(params: WindowParams, expanded: Boolean, blurEnabled: Boolean) {
        val blur = expanded && blurEnabled
        with(params) {
            flags = WindowParams.FLAG_LAYOUT_IN_SCREEN or WindowParams.FLAG_HARDWARE_ACCELERATED or
                WindowParams.FLAG_NOT_TOUCH_MODAL
            flags = flags or if (expanded) WindowParams.FLAG_ALT_FOCUSABLE_IM
                else WindowParams.FLAG_NOT_FOCUSABLE
            if (blur) flags = flags or WindowParams.FLAG_BLUR_BEHIND
            setBlurBehindRadius(if (blur) BLUR_PX else 0)
            dimAmount = 0f
        }
    }
}

/** Draw below the shortcuts, leaving the icons and quick settings sharp. */
internal class PanelBackdrop {
    fun draw(canvas: Canvas, width: Int, height: Int, blurActive: Boolean) {
        if (width <= 0 || height <= 0) return
        // The compositor blurs the live windows underneath this translucent tint.
        // When the OS disables blur, keep the real background visible as well.
        canvas.drawColor(if (blurActive) 0x25102720 else 0x80102720.toInt())
    }
}
