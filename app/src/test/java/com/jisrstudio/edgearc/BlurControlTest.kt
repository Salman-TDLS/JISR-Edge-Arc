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
