package com.jisrstudio.edgearc

import android.animation.ValueAnimator

/** The backdrop also opens behind quick settings, where the icon scene is hidden. */
internal class BlurMotion(private val onFrame: () -> Unit) {
    private var opening: ValueAnimator? = null
    private var entered = 0f
    private var dismissed = 0f
    val strength: Float get() = entered * (1f - dismissed)

    // The initial value is applied with the window resize. Only subsequent
    // frames need a separate request, so opening never flashes the full radius.
    fun open(allowed: Boolean) {
        reset()
        if (!allowed) return
        if (!ValueAnimator.areAnimatorsEnabled()) {
            entered = 1f
            return
        }
        val animator = ValueAnimator.ofFloat(0f, 1f)
        opening = animator
        animator.duration = PanelWindow.OPEN_MS
        // Ease both ends gently, independently of the faster initial icon slide.
        animator.setInterpolator { t -> t * t * (3f - 2f * t) }
        animator.addUpdateListener {
            if (opening !== it) return@addUpdateListener
            val next = it.animatedValue as Float
            if (entered != next) {
                entered = next
                onFrame()
            }
        }
        animator.start()
    }

    fun dismiss(progress: Float) {
        // Freeze the exact point reached when the user taps outside mid-entry.
        cancelOpening()
        dismissed = progress.coerceIn(0f, 1f)
        onFrame()
    }

    fun reset() {
        cancelOpening()
        entered = 0f
        dismissed = 0f
    }

    private fun cancelOpening() {
        val previous = opening
        opening = null
        previous?.cancel()
    }
}
