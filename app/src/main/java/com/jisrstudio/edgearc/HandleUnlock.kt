package com.jisrstudio.edgearc

import android.os.Handler

/**
 * SCREEN_ON and USER_PRESENT can both arrive before the keyguard finishes
 * dismissing. Check again for a limited time while the display is waking.
 * This never starts a service or wakes the device.
 */
internal class HandleUnlock(
    private val handler: Handler,
    private val ready: () -> Boolean,
    private val changed: (Boolean) -> Unit
) {
    private val delays = longArrayOf(100, 250, 500, 1000, 2000, 4000, 8000, 15000, 30000)
    private var attempt = 0
    private var awake = false
    var active = false
        private set
    private val retry = Runnable { checkState(report = false) }

    fun wake() {
        awake = true
        refresh()
    }

    // Preference and permission changes also need to reach the bank guard,
    // but must never undo an explicit screen-off event.
    fun refresh() {
        handler.removeCallbacks(retry)
        attempt = 0
        checkState(report = true)
    }

    private fun checkState(report: Boolean) {
        val before = active
        active = awake && ready()
        if (awake && !active && attempt < delays.size) {
            handler.postDelayed(retry, delays[attempt++])
        }
        if (report || active != before) changed(active)
    }

    fun sleep() {
        cancel()
        changed(false)
    }

    fun cancel() {
        awake = false
        active = false
        handler.removeCallbacks(retry)
    }
}
