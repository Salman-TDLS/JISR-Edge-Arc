package com.jisrstudio.edgearc

import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageEventsQuery
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import java.util.concurrent.Executors

internal fun Context.batteryStatus(): Int = when {
    getSystemService(ActivityManager::class.java)?.isBackgroundRestricted == true ->
        R.string.ui_restricted
    getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(packageName) == true ->
        R.string.ui_unrestricted
    else -> R.string.ui_optimized
}

internal fun Context.hasUsageAccess(): Boolean = try {
    getSystemService(AppOpsManager::class.java)?.checkOpNoThrow(
        AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName
    ) == AppOpsManager.MODE_ALLOWED
} catch (_: SecurityException) {
    false
}

internal data class ForegroundApp(val name: String, val time: Long)

/** Only the most recent resume event is used. No app history goes to disk or logs. */
internal fun UsageStatsManager.latestResume(since: Long, now: Long): ForegroundApp? {
    val resumed = UsageEvents.Event.ACTIVITY_RESUMED
    val events = if (Build.VERSION.SDK_INT >= 35) {
        queryEvents(UsageEventsQuery.Builder(since, now + 1).setEventTypes(resumed).build())
    } else {
        @Suppress("DEPRECATION")
        queryEvents(since, now + 1)
    } ?: error("Usage events unavailable")
    val event = UsageEvents.Event()
    var last: ForegroundApp? = null
    while (events.hasNextEvent()) {
        events.getNextEvent(event)
        if (event.eventType != resumed || event.packageName.isNullOrBlank()) continue
        if (event.timeStamp >= (last?.time ?: since)) last = ForegroundApp(event.packageName, event.timeStamp)
    }
    return last
}

/** Only a fresh non-bank resume can release a pause caused by launching a bank. */
internal class BankPause {
    var hidden = false
        private set
    private var earliest = 0L

    fun pause(now: Long) {
        earliest = now
        hidden = true
    }

    fun clear() {
        hidden = false
        earliest = 0
    }

    fun accept(app: ForegroundApp?, label: String?) {
        if (app == null || app.time < earliest) return
        earliest = app.time
        hidden = BankApps.matches(app.name, label)
    }
}

/**
 * Watch only while unlocked, outside our settings and with optional access.
 * A single worker makes incremental queries off the gesture/rendering thread.
 */
internal class BankGuard(
    private val context: Context,
    private val store: Store,
    private val visibility: (hidden: Boolean, manualResume: Boolean) -> Unit
) {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    // Keep a paused handle paused through a same-boot process restart. Do not
    // persist a package, label, event, time of use or any activity history.
    private val disk = context.arcPreferences()
    private val boot = HandleRecovery.bootCount(context)
    private var paused = disk.getInt("pausedBoot", Int.MIN_VALUE) == boot
    private val pause = BankPause().apply { if (paused) pause(0L) }
    private var settingsOpen = false
    private var watching = false
    private var generation = 0
    private var since = 0L
    private var checking = false
    private var unlocked = false
    private var last: ForegroundApp? = null
    private var catalog = store.choices
    private val poll = Runnable { checkForeground() }

    fun update(screenActive: Boolean) {
        unlocked = screenActive
        val enabled = store.prefs.hideBanking
        val canCheck = enabled && !store.settingsVisible && screenActive && context.hasUsageAccess()
        if (!enabled || (store.settingsVisible && !settingsOpen)) pause.clear()
        settingsOpen = store.settingsVisible
        if (watching != canCheck) {
            watching = canCheck
            generation++
            main.removeCallbacks(poll)
            checking = false
            last = null
            if (canCheck) {
                since = (System.currentTimeMillis() - 15 * 60_000L).coerceAtLeast(0)
                checking = true
                checkForeground()
            }
        }
        // A new app label can finish loading after the first usage event.
        if (store.choices !== catalog) {
            catalog = store.choices
            last?.let { classify(it) }
        }
        render()
    }

    fun launchingBank(now: Long) {
        pause.pause(now)
        last = null
        render()
    }

    fun launchFailed() {
        pause.clear()
        render()
    }

    private fun classify(app: ForegroundApp) {
        val label = catalog.firstOrNull { it.id.substringBefore('/') == app.name }?.label
        pause.accept(app, label)
    }

    private fun render() {
        if (paused != pause.hidden) {
            paused = pause.hidden
            val edit = disk.edit()
            if (paused) edit.putInt("pausedBoot", boot) else edit.remove("pausedBoot")
            edit.apply()
        }
        visibility(!unlocked || pause.hidden || checking, pause.hidden && !watching && unlocked)
    }

    private fun checkForeground() {
        if (!watching) return
        val current = generation
        val now = System.currentTimeMillis()
        val from = if (since in 0..now) since else (now - 60_000L).coerceAtLeast(0)
        worker.execute {
            val foreground = try {
                checkNotNull(context.getSystemService(UsageStatsManager::class.java)).latestResume(from, now)
            } catch (_: RuntimeException) {
                // Permission changes may race with the query. A temporary failure
                // must not advance the cursor past an unobserved bank launch.
                main.post {
                    if (!watching || generation != current) return@post
                    if (!context.hasUsageAccess()) update(unlocked)
                    else {
                        checking = true
                        render()
                        main.postDelayed(poll, 2000L)
                    }
                }
                return@execute
            }
            main.post {
                if (!watching || generation != current) return@post
                // Slight overlap tolerates delayed delivery without rereading the day's events.
                since = (now - 3000L).coerceAtLeast(0)
                if (foreground != null && foreground != last) {
                    last = foreground
                    classify(foreground)
                }
                checking = false
                render()
                main.postDelayed(poll, 500L)
            }
        }
    }

    fun close() {
        watching = false
        generation++
        main.removeCallbacksAndMessages(null)
        worker.shutdownNow()
        last = null
    }
}
