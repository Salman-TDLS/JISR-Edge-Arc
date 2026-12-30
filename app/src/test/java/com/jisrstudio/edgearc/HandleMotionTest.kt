package com.jisrstudio.edgearc

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HandleMotionTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val art by lazy { ArcPaint(app) }
    private val motion by lazy { HandleMotion(View(app)) }
    private fun waitFor(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    // Robolectric can finish every queued animation frame in a single idle().
    // Seek the live animator before draining the looper to sample a precise instant.
    private fun seek(ms: Long, expectedDuration: Long) {
        val animator = HandleMotion::class.java.getDeclaredField("animation").apply {
            isAccessible = true
        }.get(motion) as ValueAnimator
        assertTrue(animator.isStarted)
        assertEquals(expectedDuration, animator.duration)
        animator.currentPlayTime = ms
    }

    private fun draw(left: Boolean = true): Bitmap {
        val bitmap = Bitmap.createBitmap(34, 116, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val depth = canvas.saveCount
        motion.draw(canvas, art, if (left) 13f else 21f, 58f, if (left) 1f else -1f)
        assertEquals(depth, canvas.saveCount)
        return bitmap
    }

    @Test fun pullMovesInwardOnBothSidesAndStaysWithinBounds() {
        for (left in listOf(true, false)) {
            val rest = draw(left)
            motion.press(400)
            motion.drag(300f)
            val pulled = draw(left)
            val inside = if (left) 18 else 15
            assertTrue(Color.alpha(rest.getPixel(inside, 58)) < 160)
            assertTrue(Color.alpha(pulled.getPixel(inside, 58)) > 180)
            assertTrue(Color.alpha(pulled.getPixel(inside, 14)) > 180)
            assertTrue(Color.alpha(pulled.getPixel(inside, 1)) < 40)
            motion.release()
            waitFor(500)
            assertTrue(rest.sameAs(draw(left)))
        }
    }

    @Test fun shortTapCompletesPulseAndInterruptingAHoldClearsIt() {
        val rest = draw()
        motion.press(400)
        motion.open()
        motion.release()
        seek(96, 110)
        assertFalse(rest.sameAs(draw()))
        waitFor(500)
        assertTrue(rest.sameAs(draw()))
        motion.press(400)
        seek(160, 400)
        assertFalse(rest.sameAs(draw()))
        motion.reset()
        waitFor(500)
        assertTrue(rest.sameAs(draw()))
    }
}
