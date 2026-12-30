package com.jisrstudio.edgearc

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.WindowManager.LayoutParams as WindowParams

internal object PanelWindow {
    // Touch bounds and the visible pull tab are measured in dp from the safe edge.
    const val HANDLE_WIDTH = 34f
    const val HANDLE_HEIGHT = 116f
    const val TAB_INSET = 13f
    const val TAB_WIDTH = 6f
    const val TAB_LENGTH = 80f

    // WindowManager takes physical pixels. Let broad shapes show through the blur.
    private const val BLUR_PX = 105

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
    private val base = Paint(Paint.DITHER_FLAG)
    private val glow = Paint(Paint.DITHER_FLAG)
    private var cachedWidth = 0
    private var cachedHeight = 0

    fun draw(canvas: Canvas, width: Int, height: Int, blurActive: Boolean) {
        if (width <= 0 || height <= 0) return
        if (blurActive) {
            // A translucent tint for white labels. The system blurs the actual
            // windows below us without capturing or copying their contents.
            canvas.drawColor(0x3d102720)
            return
        }
        // With cross-window blur unavailable, an opaque base prevents even
        // high-contrast text from showing through. Cache both shaders across swipes.
        if (width != cachedWidth || height != cachedHeight) {
            cachedWidth = width
            cachedHeight = height
            val w = width.toFloat()
            val h = height.toFloat()
            base.shader = LinearGradient(0f, 0f, w * .23f, h, intArrayOf(
                0xff173b35.toInt(), 0xff405e54.toInt(), 0xff636750.toInt(),
                0xff315249.toInt(), 0xff173830.toInt()
            ), floatArrayOf(0f, .32f, .53f, .72f, 1f), Shader.TileMode.CLAMP)
            glow.shader = RadialGradient(w*.14f, h*.48f, maxOf(w*.75f, h*.35f),
                0x61cdac83, 0x00cdac83, Shader.TileMode.CLAMP)
        }
        canvas.drawPaint(base)
        canvas.drawPaint(glow)
    }
}
