package com.jisrstudio.edgearc

import android.graphics.Color
import android.os.Build
import android.util.Log
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout

/**
 * One UI can support live window blur independently of Android's public blur switch.
 * Keep the effect below ArcView so the icons and the quick settings sheet stay sharp.
 * This view belongs to the existing overlay and never receives input.
 */
internal class SamsungBlur(
    private val content: FrameLayout,
    private val setRadius: (View, Int) -> Unit
) {
    private var layer: View? = null
    private var lastRadius = 0
    private var failed = false

    // Return true only while One UI owns a background on the attached layer.
    fun apply(px: Int): Boolean {
        if (px <= 0) {
            clear()
            failed = false
            return false
        }
        if (failed || !content.isAttachedToWindow) return false
        if (lastRadius == px && layer?.background != null) return true
        try {
            val target = layer ?: View(content.context).also {
                it.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                layer = it
                content.addView(it, 0, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            }
            if (target.isAttachedToWindow) {
                setRadius(target, px)
                // Unsupported models can silently accept the call without installing anything.
                if (target.background != null) {
                    if (lastRadius == 0) Log.d(TAG, "One UI window blur requested at ${px}px")
                    lastRadius = px
                    return true
                }
            }
            Log.d(TAG, "No One UI background installed, using Android blur")
        } catch (error: Exception) {
            Log.w(TAG, "One UI blur request failed, using Android blur", error)
        } catch (error: LinkageError) {
            Log.w(TAG, "Incompatible One UI blur API, using Android blur", error)
        }
        failed = true // Don't retry on every frame of this dismissal.
        clear()
        return false
    }

    private fun clear() {
        val target = layer ?: return
        layer = null
        lastRadius = 0
        // Discard the layer even if the firmware retains its previous blur on reattachment.
        try {
            setRadius(target, 0)
        } catch (error: Exception) {
            Log.d(TAG, "Dropping One UI blur layer", error)
        } catch (error: LinkageError) {
            Log.d(TAG, "Dropping incompatible blur layer", error)
        }
        target.background = null
        content.removeView(target)
    }

    companion object {
        private const val TAG = "EdgeArcBlur"
        private const val WINDOW_MODE = 0

        // Optional vendor extension. Use only methods exposed to this process.
        // A missing or restricted method leaves the regular Android path in place.
        fun forPanel(panel: View): SamsungBlur? {
            if (!"samsung".equals(Build.MANUFACTURER, ignoreCase = true)) return null
            val content = panel.parent as? FrameLayout ?: return null
            return try {
                val blur = Class.forName("android.view.SemBlurInfo")
                val builder = Class.forName("android.view.SemBlurInfo\$Builder")
                val create = builder.getConstructor(Integer.TYPE)
                val radius = builder.getMethod("setRadius", Integer.TYPE)
                val color = builder.getMethod("setBackgroundColor", Integer.TYPE)
                val build = builder.getMethod("build")
                val install = View::class.java.getMethod("semSetBlurInfo", blur)
                SamsungBlur(content) { target, px ->
                    val info = if (px == 0) null else {
                        val request = create.newInstance(WINDOW_MODE)
                        radius.invoke(request, px)
                        color.invoke(request, Color.TRANSPARENT)
                        build.invoke(request)
                    }
                    install.invoke(target, info)
                }
            } catch (error: Exception) {
                Log.d(TAG, "One UI blur unavailable, using Android blur", error)
                null
            } catch (error: LinkageError) {
                Log.d(TAG, "One UI blur not linked, using Android blur", error)
                null
            }
        }
    }
}
