package com.jisrstudio.edgearc

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Canvas
import android.view.View
import android.view.animation.DecelerateInterpolator

/** Only the painted pill moves. The touch surface and gesture coordinates stay put. */
internal class HandleMotion(private val view: View) {
    private val density = view.resources.displayMetrics.density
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

    fun draw(canvas: Canvas, art: ArcPaint, x: Float, y: Float, sign: Float) {
        val t = amount
        if (t == 0f) return art.handle(canvas, x, y)
        val save = canvas.save()
        canvas.translate(sign * 6f * density * t, 0f)
        canvas.scale(1f + .32f * t, 1f + .2f * t, x, y)
        art.handle(canvas, x, y)
        canvas.restoreToCount(save)
    }
}
