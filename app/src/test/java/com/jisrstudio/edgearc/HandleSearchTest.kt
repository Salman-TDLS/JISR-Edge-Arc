package com.jisrstudio.edgearc

import android.graphics.Rect
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager.LayoutParams as Params
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 35])
class HandleSearchTest {
    private val search = HandleSearch()
    private val view = View(RuntimeEnvironment.getApplication())
    private val params = Params(Params.TYPE_APPLICATION_OVERLAY)
    private val handle = Rect(0, 0, 34, 116)

    // No overlap with the keyboard: a height-based test would miss this case.
    private fun keyboard(visible: Boolean) =
        WindowInsets.Builder().setVisible(WindowInsets.Type.ime(), visible).build()

    private fun render(expanded: Boolean = false, inAppSearch: Boolean = false) {
        PanelWindow.configure(params, expanded, blurEnabled = true)
        search.applyTo(view, params, handle, expanded, inAppSearch)
    }

    private fun assertHidden(hidden: Boolean, expanded: Boolean = false) {
        assertEquals(hidden, search.hidden)
        assertEquals(if (hidden) 0f else if (expanded) 1f else .8f, params.alpha, 0f)
        assertEquals(hidden, params.flags and Params.FLAG_NOT_TOUCHABLE != 0)
        assertEquals(if (hidden) emptyList<Rect>() else listOf(handle), view.systemGestureExclusionRects)
        assertEquals(hidden, view.importantForAccessibility == View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS)
    }

    @Test fun releasesTouchesAndBackGesturesUntilBothSearchAndKeyboardClose() {
        render()
        assertHidden(false)
        assertTrue(params.flags and Params.FLAG_NOT_FOCUSABLE != 0)
        assertTrue(params.flags and Params.FLAG_ALT_FOCUSABLE_IM != 0)
        assertTrue(search.update(keyboard(true)))
        assertFalse(search.update(keyboard(true)))
        render()
        assertHidden(true)
        assertEquals(View.VISIBLE, view.visibility)
        assertTrue(search.update(keyboard(false)))
        render(inAppSearch = true)
        assertHidden(true)
        render()
        assertHidden(false)
    }

    @Test fun touchPassesThroughAsSoonAsRetreatStarts() {
        render()
        search.update(keyboard(true))
        PanelWindow.configure(params, false, true)
        search.applyTo(view, params, handle, expanded = false, searchActive = false, retreating = true)
        assertTrue(search.hidden)
        assertTrue(params.alpha > 0f && params.alpha <= .8f)
        assertTrue(params.flags and Params.FLAG_NOT_TOUCHABLE != 0)
        assertTrue(view.systemGestureExclusionRects.isEmpty())
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS, view.importantForAccessibility)
        render()
        assertHidden(true)
        search.update(keyboard(false))
        render()
        assertHidden(false)
    }

    @Test fun keepsAnExpandedPanelUsableAndNeverOverridesBankOrLockScreenProtection() {
        search.update(keyboard(true))
        render(expanded = true)
        assertHidden(false, expanded = true)
        assertEquals(0, params.flags and Params.FLAG_NOT_FOCUSABLE)
        render()
        assertHidden(true)
        view.visibility = View.GONE
        search.update(keyboard(false))
        render()
        assertEquals(View.GONE, view.visibility)
    }
}
