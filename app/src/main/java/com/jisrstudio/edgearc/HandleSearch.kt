package com.jisrstudio.edgearc

import android.graphics.Rect
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager.LayoutParams as WindowParams

/** Observe keyboard visibility even when it doesn't intersect the narrow handle. */
internal class HandleSearch {
    private var keyboard = false
    var hidden = false
        private set

    // A GONE overlay can miss the keyboard closing while the screen is locked.
    // The next layout restores alpha and touch flags before fresh insets arrive.
    fun clearKeyboard() { keyboard = false }

    fun update(insets: WindowInsets): Boolean {
        val visible = insets.isVisible(WindowInsets.Type.ime())
        if (visible == keyboard) return false
        keyboard = visible
        return true
    }

    fun hideHandle(searchActive: Boolean) = keyboard || searchActive

    fun applyTo(view: View, params: WindowParams, exclusion: Rect, expanded: Boolean,
                searchActive: Boolean, retreating: Boolean = false) {
        // Pair with FLAG_NOT_FOCUSABLE while idle so the keyboard stays above us.
        if (!expanded) params.flags = params.flags or WindowParams.FLAG_ALT_FOCUSABLE_IM
        hidden = !expanded && hideHandle(searchActive)
        // Keep receiving insets while transparent. Only the bank and lock-screen
        // guard controls View.GONE, so dismissing the keyboard cannot unhide it.
        // Release touch immediately. Keep the retreating window within Android's
        // pass-through opacity limit until the last frame, then make it transparent.
        params.alpha = when {
            expanded -> 1f
            hidden && !retreating -> 0f
            hidden -> .8f
            else -> 1f
        }
        if (hidden) params.flags = params.flags or WindowParams.FLAG_NOT_TOUCHABLE
        view.systemGestureExclusionRects = if (hidden) emptyList() else listOf(exclusion)
        view.importantForAccessibility = when {
            hidden -> View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            expanded -> View.IMPORTANT_FOR_ACCESSIBILITY_NO
            else -> View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }
    }
}
