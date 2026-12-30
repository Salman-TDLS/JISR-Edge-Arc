package com.jisrstudio.edgearc

import android.app.AppOpsManager
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager.LayoutParams as Params
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 35])
class HandleUnlockTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val main = Handler(Looper.getMainLooper())
    private val reports = mutableListOf<Boolean>()
    private var unlocked = false
    private var checks = 0
    private val monitor = HandleUnlock(main, { checks++; unlocked }) { reports.add(it) }
    private fun advance(ms: Long) = shadowOf(main.looper).idleFor(Duration.ofMillis(ms))

    @Test fun earlyUserPresentRecoversWithoutAnotherBroadcast() {
        monitor.sleep()
        monitor.wake() // Display on
        advance(90)
        monitor.wake() // USER_PRESENT can still precede keyguard dismissal
        advance(300)
        assertFalse(monitor.active)
        assertFalse(reports.any { it })
        unlocked = true
        advance(120)
        assertTrue(monitor.active)
        assertEquals(1, reports.count { it })
        val settled = checks
        advance(70000)
        assertEquals(settled, checks)
    }

    @Test fun retriesBackOffAndStopUntilTheNextSignal() {
        monitor.wake()
        advance(1000)
        assertTrue(checks in 2..5)
        advance(65000)
        val limit = checks
        assertTrue(limit in 6..12)
        advance(65000)
        assertEquals(limit, checks)
        unlocked = true
        monitor.wake()
        assertTrue(monitor.active)
    }

    @Test fun sleepAndDetachCancelPendingWork() {
        monitor.wake()
        monitor.sleep()
        unlocked = true
        monitor.refresh() // Store update while the screen is off
        advance(5000)
        assertEquals(1, checks)
        assertFalse(monitor.active)
        unlocked = false
        monitor.wake()
        monitor.cancel()
        unlocked = true
        advance(70000)
        assertEquals(2, checks)
        assertFalse(reports.any { it })
    }

    @Test fun wakingDoesNotReleaseABankPause() {
        val ops = requireNotNull(app.getSystemService(AppOpsManager::class.java))
        shadowOf(ops).setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName,
            AppOpsManager.MODE_IGNORED)
        val store = Store.get(app)
        var hidden = true
        val guard = BankGuard(app, store) { hide, _ -> hidden = hide }
        val gate = HandleUnlock(main, { unlocked }, guard::update)
        try {
            unlocked = true
            gate.wake()
            assertFalse(hidden)
            guard.launchingBank(100L)
            gate.sleep()
            unlocked = false
            gate.wake()
            unlocked = true
            advance(500)
            assertTrue(gate.active)
            assertTrue(hidden)
            store.settingsVisibility(true)
            gate.refresh()
            assertFalse(hidden)
        } finally {
            gate.cancel()
            guard.close()
        }
    }

    @Test fun staleImeDoesNotLeaveAnInvisibleUntouchableTab() {
        val view = View(app)
        val params = Params(Params.TYPE_APPLICATION_OVERLAY)
        val search = HandleSearch()
        fun draw(editing: Boolean) {
            PanelWindow.configure(params, expanded = false, blurEnabled = false)
            search.applyTo(view, params, Rect(0, 0, 34, 116), expanded = false, searchActive = editing)
        }
        val keyboard = WindowInsets.Builder().setVisible(WindowInsets.Type.ime(), true).build()
        search.update(keyboard)
        draw(false)
        assertEquals(0f, params.alpha, 0f)
        view.visibility = View.GONE
        search.clearKeyboard()
        draw(false)
        assertEquals(View.GONE, view.visibility) // BankGuard still owns visibility
        assertEquals(1f, params.alpha, 0f)
        assertEquals(0, params.flags and Params.FLAG_NOT_TOUCHABLE)
        assertFalse(search.hidden)
        draw(true)
        assertTrue(search.hidden)
        assertTrue(search.update(keyboard))
        draw(false)
        assertTrue(search.hidden)
    }
}
