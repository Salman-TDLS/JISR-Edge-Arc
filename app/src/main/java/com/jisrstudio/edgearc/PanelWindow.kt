package com.jisrstudio.edgearc

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.Window
import android.view.WindowManager.LayoutParams as WindowParams
import kotlin.math.roundToInt

internal object PanelWindow {
    const val OPEN_MS = 430L

    // Touch bounds and the visible pull tab are measured in dp from the safe edge.
    const val HANDLE_WIDTH = 34f
    const val HANDLE_HEIGHT = 116f
    const val TAB_WIDTH = 5f
    const val TAB_LENGTH = 80f

    // Fixed at the previous slider's 100% value. Cap the compositor request at 150 px.
    fun scaledRadius(shortEdge: Int) = shortEdge.coerceAtLeast(0) * (68.8f / 768f)
    fun radius(shortEdge: Int) = if (shortEdge <= 0) 0 else
        scaledRadius(shortEdge).roundToInt().coerceIn(1, 150)

    // One transparent window lives through the whole gesture, including the first swipe.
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

    fun applyBlur(params: WindowParams, expanded: Boolean, shortEdge: Int,
                  strength: Float, samsung: SamsungBlur? = null) {
        val px = if (!expanded) 0 else
            (radius(shortEdge) * strength.coerceIn(0f, 1f)).roundToInt()
        // Only one compositor request at a time. A zero radius also releases One UI's layer.
        val behind = if (samsung?.apply(px) == true) 0 else px
        params.flags = if (behind > 0) params.flags or WindowParams.FLAG_BLUR_BEHIND
            else params.flags and WindowParams.FLAG_BLUR_BEHIND.inv()
        params.setBlurBehindRadius(behind)
    }
}
