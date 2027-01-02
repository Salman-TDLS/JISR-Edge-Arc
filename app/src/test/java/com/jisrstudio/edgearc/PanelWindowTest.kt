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
import android.widget.FrameLayout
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

    @Test fun fullStrengthFadesToZeroWithoutShadingOrChangingFocus() {
        val params = Params(Params.TYPE_APPLICATION_OVERLAY)
        fun has(mask: Int) = params.flags and mask != 0
        fun check(strength: Float, px: Int, open: Boolean = true) {
            PanelWindow.configure(params, open)
            PanelWindow.applyBlur(params, open, 1080, strength)
            assertEquals(Params.TYPE_APPLICATION_OVERLAY, params.type)
            assertEquals(px > 0, has(Params.FLAG_BLUR_BEHIND))
            assertEquals(px, params.blurBehindRadius)
            assertTrue(has(Params.FLAG_NOT_TOUCH_MODAL))
            assertEquals(!open, has(Params.FLAG_NOT_FOCUSABLE))
            assertFalse(has(Params.FLAG_DIM_BEHIND))
            assertEquals(0f, params.dimAmount, 0f)
        }
        check(0f, 0)
        check(.5f, 49)
        check(1f, 97)
        check(.5f, 49)
        check(0f, 0)
        check(1f, 0, open = false)
    }

    @Test @Config(sdk = [35]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun panelNeverPaintsAFullScreenShade() {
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
        assertEquals(0, opacity())
        view.reset()
        assertEquals(0, opacity())
    }

    @Test fun radiusMatchesTheOldMaximumAcrossDisplays() {
        assertEquals(0, PanelWindow.radius(0))
        assertEquals(69, PanelWindow.radius(768))
        assertEquals(97, PanelWindow.radius(1080))
        assertEquals(129, PanelWindow.radius(1440))
        assertEquals(150, PanelWindow.radius(4000))
    }

    private fun withPanel(block: (FrameLayout, View) -> Unit) {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val container = FrameLayout(controller.get())
            val panel = View(controller.get())
            container.addView(panel)
            controller.get().setContentView(container)
            assertTrue(container.isAttachedToWindow)
            block(container, panel)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test fun samsungUsesOneBackdropAndDropsItOnFadeOrImmediateClose() = withPanel { root, panel ->
        val params = Params(Params.TYPE_APPLICATION_OVERLAY)
        val radii = mutableListOf<Int>()
        val vendor = SamsungBlur(root) { target, px ->
            radii.add(px)
            if (px > 0) target.setBackgroundColor(Color.TRANSPARENT) else target.background = null
        }
        fun draw(strength: Float, open: Boolean = true) {
            PanelWindow.configure(params, open)
            PanelWindow.applyBlur(params, open, 1080, strength, vendor)
            assertEquals(0, params.flags and (Params.FLAG_BLUR_BEHIND or Params.FLAG_DIM_BEHIND))
            assertEquals(0, params.blurBehindRadius)
        }
        draw(0f)
        assertEquals(1, root.childCount)
        draw(.5f)
        val layer = root.getChildAt(0)
        assertSame(panel, root.getChildAt(1))
        assertFalse(layer.isClickable)
        draw(1f)
        draw(1f)
        draw(.5f)
        assertSame(layer, root.getChildAt(0))
        draw(0f)
        assertEquals(1, root.childCount)
        assertSame(panel, root.getChildAt(0))
        draw(1f)
        assertNotSame(layer, root.getChildAt(0))
        draw(1f, open = false)
        assertEquals(1, root.childCount)
        assertEquals(listOf(49, 97, 49, 0, 97, 0), radii)
    }

    @Test fun missingOrRestrictedSamsungEffectFallsBackWithoutExtraViews() = withPanel { root, panel ->
        val params = Params(Params.TYPE_APPLICATION_OVERLAY)
        for (failure in listOf(null, SecurityException(), NoSuchMethodError())) {
            var attempts = 0
            val vendor = SamsungBlur(root) { _, px ->
                if (px > 0) attempts++
                if (failure != null) throw failure
            }
            PanelWindow.configure(params, true)
            PanelWindow.applyBlur(params, true, 1080, 1f, vendor)
            assertEquals(97, params.blurBehindRadius)
            PanelWindow.applyBlur(params, true, 1080, .5f, vendor)
            assertEquals(49, params.blurBehindRadius)
            assertEquals(1, attempts)
            assertEquals(1, root.childCount)
            assertSame(panel, root.getChildAt(0))
            PanelWindow.applyBlur(params, false, 1080, 0f, vendor)
            assertEquals(0, params.blurBehindRadius)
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
            assertEquals(0xff586568.toInt(), pixel(0))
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
