package com.jisrstudio.edgearc

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.os.SystemClock
import android.os.Vibrator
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

    @Test fun useModerateBlurOnlyWhileOpenAndEnabled() {
        val params = Params(Params.TYPE_APPLICATION_OVERLAY)
        fun has(mask: Int) = params.flags and mask != 0
        for (enabled in listOf(true, false, true)) {
            PanelWindow.configure(params, true, enabled)
            assertEquals(Params.TYPE_APPLICATION_OVERLAY, params.type)
            assertEquals(enabled, has(Params.FLAG_BLUR_BEHIND))
            assertEquals(if (enabled) 98 else 0, params.blurBehindRadius)
            assertTrue(has(Params.FLAG_NOT_TOUCH_MODAL))
            assertFalse(has(Params.FLAG_NOT_FOCUSABLE))
            assertFalse(has(Params.FLAG_DIM_BEHIND))
            assertEquals(0f, params.dimAmount, 0f)
        }
        PanelWindow.configure(params, false, true)
        assertFalse(has(Params.FLAG_DIM_BEHIND or Params.FLAG_BLUR_BEHIND))
        assertEquals(0, params.blurBehindRadius)
        assertTrue(has(Params.FLAG_NOT_FOCUSABLE))
    }

    @Test @Config(sdk = [35]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun lighterBlurAndFallbackUseTranslucentTintsOnlyWhileOpen() {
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
        assertEquals(20, tint)
        view.blurActive = false
        assertEquals(66, opacity())
        view.blurActive = true
        assertEquals(tint, opacity())
        view.reset()
        assertEquals(0, opacity())
    }

    @Test @Config(sdk = [35]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun fallbackUsesTheUnderlyingWindowsInBothOrientations() {
        val backdrop = PanelBackdrop()
        for ((w,h) in listOf(360 to 800, 800 to 360, 240 to 360)) {
            fun render(background: Int): Bitmap {
                val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                image.eraseColor(background)
                backdrop.draw(Canvas(image), w, h, false)
                return image
            }
            val dark = render(Color.BLACK)
            val light = render(Color.WHITE)
            assertFalse(dark.sameAs(light))
            assertEquals(dark.getPixel(0, 0), dark.getPixel(w/2, h/2))
        }
    }

    private val motor get() = shadowOf(requireNotNull(app.getSystemService(Vibrator::class.java)))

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
            assertArrayEquals(longArrayOf(21L), motor.pattern)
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
        assertArrayEquals(longArrayOf(28L), motor.pattern)
        v.touch(MotionEvent.ACTION_UP, 351f, 457f)
        assertTrue(host.expanded)
        v.dispose()
        controller.pause().stop().destroy()
    }

    @Test @Config(sdk = [35]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun slimGrayTabMeetsBothEdgesAndArrowsStaySmall() {
        val w = PanelWindow.HANDLE_WIDTH.toInt()
        val h = PanelWindow.HANDLE_HEIGHT.toInt()
        for (left in listOf(true, false)) {
            Store.get(app).update { Prefs(setup=true, left=left) }
            val v = ArcView(app, host)
            fun size(px: Int) = View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY)
            v.measure(size(w), size(h))
            v.layout(0,0,w,h)
            val image = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
            v.draw(Canvas(image))
            fun pixel(inward: Int, dy: Int = 0) =
                image.getPixel(if (left) inward else w-1-inward, h/2+dy)
            assertEquals(0xff42464b.toInt(), pixel(0))
            assertTrue(Color.alpha(pixel(0,-36)) > 180)
            assertTrue(Color.alpha(pixel(0,36)) > 180)
            for (x in 1..4) assertEquals(pixel(0), pixel(x))
            assertEquals(0, Color.alpha(pixel(5)))
            assertEquals(0, Color.alpha(pixel(13)))
            assertTrue(Color.alpha(pixel(4,-40)) < 50)
            assertEquals(34, w)
            assertEquals(116, h)
            v.dispose()
        }
        val arrow = Bitmap.createBitmap(48,48,Bitmap.Config.ARGB_8888)
        ArcPaint(app).tip(Canvas(arrow),24f,24f,0f,false)
        val occupied = (0..47).filter { x -> (0..47).any { y -> Color.alpha(arrow.getPixel(x,y)) >= 150 } }
        assertTrue(occupied.size in 9..12)
    }
}
