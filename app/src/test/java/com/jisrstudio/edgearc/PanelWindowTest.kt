package com.jisrstudio.edgearc

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager.LayoutParams as Params
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 35], qualifiers = "w360dp-h800dp-mdpi")
class PanelWindowTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val host = object : ArcHost {
        var expanded = false
        override fun expand() { expanded = true }
        override fun collapse() { expanded = false }
        override fun position(left: Boolean, height: Float) = error("Unexpected height adjustment")
        override fun launch(item: Entry) = error("Unexpected launch")
        override fun info(item: Entry) = error("Unexpected info")
        override fun openManager() = error("Unexpected editor")
    }

    @Test fun blurScalesAndOnlyAffectsTheOpenPanel() {
        val params = Params(Params.TYPE_APPLICATION_OVERLAY)
        fun has(mask: Int) = params.flags and mask != 0
        for (density in listOf(1f, 2f, 3f, 5f)) {
            PanelWindow.configure(params, density, true, true)
            assertEquals(Params.TYPE_APPLICATION_OVERLAY, params.type)
            assertTrue(has(Params.FLAG_BLUR_BEHIND))
            assertEquals((26*density).toInt().coerceIn(32, 96), params.blurBehindRadius)
            assertTrue(has(Params.FLAG_NOT_TOUCH_MODAL))
            assertFalse(has(Params.FLAG_NOT_FOCUSABLE))
            PanelWindow.configure(params, density, true, false)
            assertFalse(has(Params.FLAG_BLUR_BEHIND))
            assertEquals(0, params.blurBehindRadius)
            assertTrue(has(Params.FLAG_DIM_BEHIND))
            assertTrue(params.dimAmount > 0f)
            PanelWindow.configure(params, density, false, true)
            assertEquals(0f, params.dimAmount, 0f)
            assertFalse(has(Params.FLAG_DIM_BEHIND or Params.FLAG_BLUR_BEHIND))
            assertEquals(0, params.blurBehindRadius)
            assertTrue(has(Params.FLAG_NOT_FOCUSABLE))
        }
    }

    @Test @Config(sdk = [35]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun fallbackShadeIsDrawnBehindTheArcAndClearsOnClose() {
        Store.get(app).update { Prefs(setup = true, pins = listOf(Store.ALL)) }
        val view = ArcView(app, host)
        fun size(px: Int) = View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY)
        view.measure(size(360), size(800))
        view.layout(0, 0, 360, 800)
        val bitmap = Bitmap.createBitmap(360, 800, Bitmap.Config.ARGB_8888)
        fun opacity(): Int {
            bitmap.eraseColor(Color.TRANSPARENT)
            view.draw(Canvas(bitmap))
            return Color.alpha(bitmap.getPixel(40, 120))
        }
        assertEquals(0, opacity())
        view.performClick()
        view.blurActive = true
        val tint = opacity()
        assertTrue(tint > 0)
        view.blurActive = false
        assertTrue(opacity() > tint)
        view.reset()
        assertEquals(0, opacity())
    }

    private fun View.touch(action: Int, x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(now, now, action, x, y, 0)
        dispatchTouchEvent(event)
        event.recycle()
    }

    @Test fun shortSwipeAndTapGiveOpeningFeedback() {
        for (swipe in listOf(true, false)) {
            Store.get(app).update { Prefs(setup = true, swipe = swipe, pins = listOf(Store.ALL)) }
            val v = ArcView(app, host)
            v.touch(MotionEvent.ACTION_DOWN, 336f, 448f)
            if (swipe) v.touch(MotionEvent.ACTION_MOVE, 311f, 448f)
            v.touch(MotionEvent.ACTION_UP, if (swipe) 311f else 336f, 448f)
            assertTrue(host.expanded)
            val expected = if (swipe) HapticFeedbackConstants.GESTURE_START else HapticFeedbackConstants.VIRTUAL_KEY
            assertEquals(expected, shadowOf(v).lastHapticFeedbackPerformed())
            v.dispose()
        }
    }

    @Test fun holdWithSmallDriftStillEntersQuickSettings() {
        Store.get(app).update { Prefs(setup = true, swipe = true, pins = listOf(Store.ALL)) }
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val v = ArcView(controller.get(), host)
        controller.get().setContentView(v)
        v.touch(MotionEvent.ACTION_DOWN, 355f, 448f)
        v.touch(MotionEvent.ACTION_MOVE, 351f, 457f)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ViewConfiguration.getLongPressTimeout()+50L))
        assertTrue(host.expanded)
        assertEquals(HapticFeedbackConstants.LONG_PRESS, shadowOf(v).lastHapticFeedbackPerformed())
        v.touch(MotionEvent.ACTION_UP, 351f, 457f)
        assertTrue(host.expanded)
        v.dispose()
        controller.pause().stop().destroy()
    }
}
