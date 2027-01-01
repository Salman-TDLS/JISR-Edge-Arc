package com.jisrstudio.edgearc

import android.animation.ValueAnimator
import android.app.Activity
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 35], qualifiers = "w360dp-h800dp-mdpi")
class DismissFadeTest {
    private class Host : ArcHost {
        var active = false
        var collapses = 0
        var progress = 0f
        override fun expand() { active = true; progress = 0f }
        override fun collapse() { active = false; collapses++ }
        override fun setDismissProgress(progress: Float) { this.progress = progress }
        override fun position(left: Boolean, height: Float) = error("Unexpected movement")
        override fun launch(item: Entry) = error("Unexpected launch")
        override fun info(item: Entry) = error("Unexpected info")
        override fun openManager() = error("Unexpected editor")
    }

    private fun withPanel(test: (ArcView, Host) -> Unit) {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        Store.get(activity).update { Prefs(setup = true, pins = listOf(Store.ALL)) }
        val host = Host()
        val view = ArcView(activity, host)
        activity.setContentView(view)
        try {
            test(view, host)
        } finally {
            view.dispose()
            controller.pause().stop().destroy()
        }
    }

    private fun ArcView.tapOutside() {
        val now = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(now, now, action, 2f, 6f, 0)
            dispatchTouchEvent(event)
            event.recycle()
        }
    }

    // Seek before draining the looper so the test can observe the middle of the fade.
    private fun ArcView.fade() = ArcView::class.java.getDeclaredField("dismissAnim")
        .apply { isAccessible = true }.get(this) as ValueAnimator

    @Test fun outsideTapFadesTheArcAndQuickSettingsWithTheBlur() = withPanel { view, host ->
        for (quick in listOf(false, true)) {
            if (quick) view.performLongClick() else view.performClick()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
            val content = view.getChildAt(if (quick) 1 else 0)
            val start = content.alpha
            val previous = host.collapses
            view.tapOutside()
            val fade = view.fade()
            assertEquals(170L, fade.duration)
            fade.currentPlayTime = 75
            assertTrue(host.active)
            assertTrue(content.alpha > 0f && content.alpha < start)
            assertEquals(start * (1f - host.progress), content.alpha, .001f)
            assertEquals(1f, view.alpha, 0f)
            view.tapOutside()
            assertSame(fade, view.fade())
            fade.end()
            assertFalse(host.active)
            assertEquals(previous + 1, host.collapses)
            assertEquals(1, view.childCount)
            assertEquals(1f, view.getChildAt(0).alpha, 0f)
        }
    }

    @Test fun resetDuringFadeIsImmediateAndDoesNotCollapseTheNextOpening() = withPanel { view, host ->
        view.performClick()
        view.tapOutside()
        val fade = view.fade()
        fade.currentPlayTime = 60
        view.reset()
        assertFalse(host.active)
        assertFalse(fade.isStarted)
        view.performClick()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
        assertTrue(host.active)
        assertEquals(1, host.collapses)
        assertEquals(0f, host.progress, 0f)
        assertEquals(1f, view.getChildAt(0).alpha, 0f)
    }
}
