package com.jisrstudio.edgearc

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Canvas
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import kotlin.math.abs

/** Only the painted tab moves. The touch surface and gesture coordinates stay put. */
internal class HandleMotion(private val view: View) {
    private val density = view.resources.displayMetrics.density
    private val tab = EdgeTab()
    private var reveal = 1f
    private var target = 1f
    private var slide: ValueAnimator? = null
    private var pressure = 0f
    private var pull = 0f
    private var down = false
    private var opening = false
    private val amount get() = pressure + (1f - pressure) * pull

    private val animation = ValueAnimator().apply {
        interpolator = DecelerateInterpolator()
        addUpdateListener {
            pressure = it.animatedValue as Float
            view.invalidate()
        }
        addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (!opening) return
                if (down) animateTo(.65f, 170) else settle()
            }
        })
    }

    private fun animateTo(target: Float, ms: Long, peak: Boolean = false) {
        opening = false
        animation.cancel()
        if (!ValueAnimator.areAnimatorsEnabled()) {
            reset()
            return
        }
        opening = peak
        animation.setFloatValues(pressure, target)
        animation.duration = ms
        animation.start()
    }

    fun press(holdTime: Long) {
        down = true
        pressure = amount
        pull = 0f
        animateTo(.65f, holdTime.coerceIn(140L, 550L))
    }

    fun drag(inwardDp: Float) {
        if (!down) return
        if (!ValueAnimator.areAnimatorsEnabled()) {
            reset()
            return
        }
        // Track the finger directly, without restarting an animator for each motion event.
        val next = (inwardDp / 30f).coerceIn(0f, .85f)
        if (pull != next) {
            pull = next
            view.invalidate()
        }
    }

    fun open() = animateTo(1f, 110, peak = true)

    fun release() {
        if (!down) return
        down = false
        // A short tap must still reach its peak before returning to rest.
        if (!opening) settle()
    }

    private fun settle() {
        pressure = amount
        pull = 0f
        animateTo(0f, 240)
    }

    fun reset() {
        opening = false
        down = false
        animation.cancel()
        pressure = 0f
        pull = 0f
        view.invalidate()
    }

    // Independent from touch feedback. Repeated IME insets never restart an
    // animation, and reversing mid-slide continues from the current frame.
    fun setHidden(hidden: Boolean, animate: Boolean, onRetreated: () -> Unit): Boolean {
        val end = if (hidden) 0f else 1f
        val smooth = animate && ValueAnimator.areAnimatorsEnabled()
        if (target == end && (slide == null || smooth)) return hidden && slide != null
        val previous = slide
        slide = null
        previous?.cancel()
        target = end
        if (!smooth || reveal == end) {
            reveal = end
            view.invalidate()
            return false
        }
        val motion = ValueAnimator.ofFloat(reveal, end)
        slide = motion
        motion.duration = ((if (hidden) 220 else 280) * abs(end - reveal)).toLong().coerceAtLeast(60L)
        motion.interpolator = PathInterpolator(.33f, 0f, .2f, 1f)
        motion.addUpdateListener {
            reveal = it.animatedValue as Float
            view.invalidate()
        }
        motion.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (slide !== animation) return
                slide = null
                reveal = end
                view.invalidate()
                if (hidden) onRetreated()
            }
        })
        motion.start()
        return hidden && slide != null
    }

    fun draw(canvas: Canvas, edge: Float, y: Float, sign: Float) {
        val t = amount
        tab.draw(canvas, edge, y, sign, (PanelWindow.TAB_WIDTH + 6f*t) * density,
            PanelWindow.TAB_LENGTH * density * (1f + .2f*t), reveal)
    }
}
