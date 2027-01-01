package com.jisrstudio.edgearc

import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.SeekBar
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 35], qualifiers = "en-w360dp-h800dp-mdpi")
class BlurControlTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val store get() = Store.get(app)

    private fun View.walk(): List<View> = if (this is ViewGroup)
        listOf(this) + (0 until childCount).flatMap { getChildAt(it).walk() } else listOf(this)

    private fun appearance() = settingsPage(app, store, {}, {}, {}).walk()
        .filterIsInstance<BlurControl>().single().walk()

    @Test fun methodToggleKeepsStrengthAndUpdatesItsAccessibleState() {
        store.update { Prefs(setup = true, blurPercent = 72) }
        val activity = Robolectric.buildActivity(ArcActivity::class.java).setup()
        val page = activity.get().window.decorView.walk()
        val toggle = page.single { it.contentDescription == "Blur method" }
        val slider = page.filterIsInstance<BlurControl>().single().walk().filterIsInstance<SeekBar>().single()
        assertEquals("Screen", toggle.stateDescription)
        assertTrue(toggle.performClick())
        assertEquals("Window", toggle.stateDescription)
        assertTrue(store.prefs.windowBlur)
        assertTrue(app.arcPreferences().getBoolean("windowBlur", false))
        assertEquals(72, slider.progress)
        val rebuilt = settingsPage(app, store, {}, {}, {}).walk()
        assertEquals("Window", rebuilt.single { it.contentDescription == "Blur method" }.stateDescription)
        assertTrue(toggle.performClick())
        assertEquals("Screen", toggle.stateDescription)
        assertFalse(store.prefs.windowBlur)
        assertFalse(app.arcPreferences().getBoolean("windowBlur", true))
        assertEquals(72, store.prefs.blurPercent)
        activity.pause().stop().destroy()
    }

    @Test fun settingsSupportAccessibilityAndKeepTheLastSelection() {
        store.update { Prefs(setup = true) }
        val controls = appearance()
        val slider = controls.filterIsInstance<SeekBar>().single()
        assertEquals("Background blur", slider.contentDescription)
        assertEquals(50, slider.progress)
        assertEquals(100, slider.max)
        fun select(percent: Int, label: String) {
            val args = Bundle().apply {
                putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, percent.toFloat())
            }
            assertTrue(slider.performAccessibilityAction(
                AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id, args))
            assertEquals(percent, store.prefs.blurPercent)
            assertEquals(label, slider.stateDescription)
            assertEquals(percent, app.arcPreferences().getInt("blurPercent", -1))
            assertTrue(controls.filterIsInstance<TextView>().any { it.text == label })
        }
        select(0, "Off")
        select(100, "100%")
        select(64, "64%")
        assertEquals(64, appearance().filterIsInstance<SeekBar>().single().progress)
    }

    @Test fun dragShowsChangesImmediatelyAndSavesOnceOnRelease() {
        store.update { Prefs(setup = true, blurPercent = 35) }
        val bar = appearance().filterIsInstance<SeekBar>().single()
        bar.layout(0, 0, 320, 48)
        val now = SystemClock.uptimeMillis()
        fun touch(action: Int, x: Float) {
            val event = MotionEvent.obtain(now, now, action, x, 24f, 0)
            bar.dispatchTouchEvent(event)
            event.recycle()
        }
        // SeekBar preserves the finger offset from the thumb for the whole gesture.
        val track = bar.width - bar.paddingLeft - bar.paddingRight
        val center = bar.paddingLeft + track * bar.progress.toFloat() / bar.max
        touch(MotionEvent.ACTION_DOWN, center)
        touch(MotionEvent.ACTION_MOVE, 240f)
        assertTrue(bar.progress in 36..99)
        assertEquals("${bar.progress}%", bar.stateDescription)
        assertEquals(35, store.prefs.blurPercent)
        touch(MotionEvent.ACTION_MOVE, 320f)
        assertEquals("100%", bar.stateDescription)
        assertEquals(35, store.prefs.blurPercent)
        touch(MotionEvent.ACTION_UP, 320f)
        assertEquals(100, store.prefs.blurPercent)
    }
}
