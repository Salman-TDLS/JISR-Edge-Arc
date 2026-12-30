package com.jisrstudio.edgearc

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager.LayoutParams as WindowParams
import kotlin.math.roundToInt

internal object PanelWindow {
    // Touch bounds and the visible pull tab are measured in dp from the safe edge.
    const val HANDLE_WIDTH = 34f
    const val HANDLE_HEIGHT = 116f
    const val TAB_WIDTH = 5f
    const val TAB_LENGTH = 80f

    // The reference softens detail over roughly 17 px (Gaussian sigma) per
    // 768 px of width. The compositor takes a radius, not a Gaussian sigma.
    // OEM kernels differ. Scale with the shorter physical edge, not density.
    fun radius(shortEdge: Int) = (shortEdge * (34.4f / 768f)).roundToInt().coerceIn(1, 150)

    fun configure(params: WindowParams, expanded: Boolean, blurEnabled: Boolean,
                  shortEdge: Int = 0, surface: PanelSurface? = null) {
        val requested = if (expanded && blurEnabled && shortEdge > 0) radius(shortEdge) else 0
        // Never stack two blur kernels. Blur behind remains available for a plain overlay.
        val behind = if (surface?.setBackgroundBlur(requested) == true) 0 else requested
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

/**
 * One overlay, from first touch to dismissal. A translucent window lets Android
 * blur content within our bounds, independently of the system dim layer. Never
 * call Dialog.show() or add a second view above the user's apps.
 */
internal class PanelSurface private constructor(val root: View, private val window: Window?) {
    private var radius = 0

    fun setBackgroundBlur(px: Int): Boolean {
        val target = window ?: return false
        if (px == radius) return true
        return try {
            target.setBackgroundBlurRadius(px)
            radius = px
            true
        } catch (_: RuntimeException) {
            false
        }
    }

    companion object {
        fun create(content: View, blurAvailable: Boolean): PanelSurface {
            if (blurAvailable) {
                try {
                    val window = requireNotNull(Dialog(content.context, R.style.EdgeGlass).window)
                    window.setType(WindowParams.TYPE_APPLICATION_OVERLAY)
                    window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                    window.setDecorFitsSystemWindows(false)
                    window.setContentView(content)
                    return PanelSurface(window.decorView, window)
                } catch (_: RuntimeException) {
                    (content.parent as? ViewGroup)?.removeView(content)
                }
            }
            return PanelSurface(content, null)
        }
    }
}
