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
        motion.draw(canvas, if (left) 0f else 34f, 58f, if (left) 1f else -1f)
        assertEquals(depth, canvas.saveCount)
        return bitmap
    }

    @Test fun pullMovesInwardOnBothSidesAndStaysWithinBounds() {
        for (left in listOf(true, false)) {
            val rest = draw(left)
            motion.press(400)
            motion.drag(300f)
            val pulled = draw(left)
            val inside = if (left) 6 else 27
            assertTrue(Color.alpha(rest.getPixel(inside, 58)) < 160)
            assertEquals(255, Color.alpha(pulled.getPixel(if (left) 0 else 33, 58)))
            assertTrue(Color.alpha(pulled.getPixel(inside, 58)) > 180)
            assertTrue(Color.alpha(pulled.getPixel(inside, 17)) > 180)
            assertTrue(Color.alpha(pulled.getPixel(inside, 1)) < 40)
            motion.release()
            waitFor(500)
            assertTrue(rest.sameAs(draw(left)))
        }
    }

    private fun slide() = HandleMotion::class.java.getDeclaredField("slide").apply {
        isAccessible = true
    }.get(motion) as ValueAnimator

    @Test fun searchRetreatsAndReturnsOnBothSides() {
        for (left in listOf(false, true)) {
            val rest = draw(left)
            val edge = if (left) 0 else 33
            var finished = 0
            assertTrue(motion.setHidden(true, true) { finished++ })
            val hiding = slide()
            assertEquals(220L, hiding.duration)
            hiding.currentPlayTime = 100L
            val mid = draw(left)
            assertTrue(Color.alpha(mid.getPixel(edge,58)) in 1..254)
            assertEquals(0, Color.alpha(mid.getPixel(if (left) 4 else 29,58)))
            assertTrue(motion.setHidden(true, true) { fail("Restarted for duplicate insets") })
            assertSame(hiding, slide())
            hiding.end()
            assertEquals(1, finished)
            val empty = draw(left)
            assertTrue((0 until empty.width).all { Color.alpha(empty.getPixel(it,58)) == 0 })
            assertFalse(motion.setHidden(false, true) { fail("Return cannot hide the window") })
            val returning = slide()
            assertEquals(280L, returning.duration)
            returning.currentPlayTime = 120L
            assertTrue(Color.alpha(draw(left).getPixel(edge,58)) in 1..254)
            returning.end()
            assertTrue(rest.sameAs(draw(left)))
        }
    }

    @Test fun interruptedSearchReversesFromCurrentFrameAndNeverCompletesStaleHide() {
        val rest = draw()
        motion.setHidden(true, true) { fail("A canceled hide cannot change the window") }
        slide().currentPlayTime = 93L
        val turning = draw()
        motion.setHidden(false, true) {}
        assertTrue(turning.sameAs(draw()))
        slide().end()
        assertTrue(rest.sameAs(draw()))
        // Starting while a keyboard is already open must not flash the tab.
        assertFalse(motion.setHidden(true, false) { fail("No animated callback") })
        assertEquals(0, Color.alpha(draw().getPixel(0,58)))
        motion.setHidden(false, false) {}
        assertTrue(rest.sameAs(draw()))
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
