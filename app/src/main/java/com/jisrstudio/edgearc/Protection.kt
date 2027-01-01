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
import android.os.SystemClock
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

/** On startup only the latest app matters. While watching, catch even a bank that
 * returns straight to the launcher between polls. Never replay an old banking
 * session when the user deliberately turns the tile back on after leaving it. */
internal fun UsageStatsManager.resumeToCheck(
    since: Long, now: Long, startedAt: Long, catalog: List<Entry>
): ForegroundApp? {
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
        if (event.timeStamp !in since..now) continue
        val app = ForegroundApp(event.packageName, event.timeStamp)
        if (app.time >= startedAt && app.isBank(catalog)) return app
        if (last == null || app.time >= last.time) last = app
    }
    return last
}

internal fun ForegroundApp.isBank(catalog: List<Entry>): Boolean {
    if (BankApps.matches(name)) return true
    val label = catalog.firstOrNull { it.id.substringBefore('/') == name }?.label ?: return false
    return BankApps.matches(name, label)
}

/** Main-thread owner of the normal foreground check and the windowless bank pause. */
internal class BankGuard(
    private val context: Context,
    private val store: Store,
    private val stop: () -> Unit,
    private val removeWindow: () -> Boolean = { true },
    private val visibility: (hidden: Boolean) -> Unit
) {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val preferences = context.arcPreferences()
    private val boot = HandleRecovery.bootCount(context)
    private var watching = false
    private var generation = 0
    private var since = 0L
    private var startedAt = 0L
    private var checking = false
    private var unlocked = false
    private var last: ForegroundApp? = null
    private var catalog = store.choices
    private var returning: BankReturn? = if (preferences.getInt("bankPauseBoot", -2) == boot)
        BankReturn(null, lookback()) else null
    private var cancelledLaunch: (() -> Unit)? = null
    private var candidate: ForegroundApp? = null
    private var stableSince = 0L
    private val poll = Runnable { checkForeground() }

    private fun lookback() = (System.currentTimeMillis() - 15 * 60_000L).coerceAtLeast(0)

    private fun invalidateChecks() {
        generation++
        main.removeCallbacks(poll)
        watching = false
        checking = false
        candidate = null
        last = null
    }

    fun update(screenActive: Boolean) {
        unlocked = screenActive
        val enabled = store.prefs.hideBanking && context.hasUsageAccess()
        val banking = returning != null
        if (banking && !enabled) return stop()
        val canCheck = enabled && screenActive && (banking || !store.settingsVisible)
        if (watching != canCheck) {
            invalidateChecks()
            watching = canCheck
            checking = canCheck
            if (canCheck) {
                startedAt = System.currentTimeMillis()
                since = lookback()
                checkForeground()
            }
        }
        if (catalog !== store.choices) {
            catalog = store.choices
            val app = last
            if (app != null && app.isBank(catalog)) {
                pause(app.name, app.time, direct = false)
                return
            }
        }
        visibility(!unlocked || checking || banking)
    }

    /** A direct launch must finish removing the window before the caller can dispatch. */
    fun pause(pkg: String, time: Long, direct: Boolean): Boolean {
        val previous = returning
        invalidateChecks()
        val next = BankReturn(pkg, time)
        returning = next
        // Launch and any failure callback are synchronous on the main looper.
        // A second tap must not discard an existing pause if dispatch fails.
        cancelledLaunch = if (!direct) null else {
            {
                if (previous == null) finishPause()
                else {
                    invalidateChecks()
                    returning = previous
                    update(unlocked)
                }
            }
        }
        if (direct) main.post { if (returning === next) cancelledLaunch = null }
        // Only remember that a pause is active in this boot. No package or event on disk.
        preferences.edit().putInt("bankPauseBoot", boot).apply()
        if (!removeWindow()) {
            stop()
            return false
        }
        update(unlocked)
        return true
    }

    fun cancelLaunch() {
        val cancel = cancelledLaunch ?: return
        cancelledLaunch = null
        cancel()
    }

    private fun finishPause() {
        invalidateChecks()
        returning = null
        cancelledLaunch = null
        preferences.edit().remove("bankPauseBoot").apply()
        // Do one more foreground check before adding the window. This also
        // prevents replaying a completed bank visit from the overlap period.
        update(unlocked)
    }

    private fun checkForeground() {
        if (!watching) return
        if (!context.hasUsageAccess()) return update(unlocked)
        val current = generation
        val now = System.currentTimeMillis()
        if (now < startedAt) startedAt = now
        val from = if (since in 0..now) since else (now - 60_000L).coerceAtLeast(0)
        val start = startedAt
        val apps = store.choices
        val returningNow = returning
        worker.execute {
            val foreground = try {
                if (returningNow != null) returningNow.candidate(context, apps, now)
                else checkNotNull(context.getSystemService(UsageStatsManager::class.java))
                    .resumeToCheck(from, now, start, apps)
            } catch (_: RuntimeException) {
                main.post {
                    if (!watching || generation != current) return@post
                    if (!context.hasUsageAccess()) update(unlocked)
                    else {
                        candidate = null
                        checking = true
                        visibility(true)
                        main.postDelayed(poll, 2000L)
                    }
                }
                return@execute
            }
            main.post {
                if (!watching || generation != current) return@post
                if (returningNow != null) {
                    // Require a stable ordinary foreground across repeated checks.
                    // A timer alone can never end a banking pause.
                    val next = foreground?.takeUnless { it.isBank(store.choices) }
                    if (next != candidate) {
                        candidate = next
                        stableSince = SystemClock.elapsedRealtime()
                    } else if (next != null && SystemClock.elapsedRealtime() - stableSince >= 850L) {
                        if (!context.hasUsageAccess()) stop() else finishPause()
                        return@post
                    }
                } else {
                    since = (now - 3000L).coerceAtLeast(0)
                    if (foreground != null && foreground != last) {
                        if (foreground.isBank(store.choices)) {
                            pause(foreground.name, foreground.time, direct = false)
                            return@post
                        }
                        last = foreground
                    }
                    checking = false
                    visibility(!unlocked)
                }
                if (watching && current == generation) main.postDelayed(poll, 350L)
            }
        }
    }

    fun close() {
        invalidateChecks()
        main.removeCallbacksAndMessages(null)
        worker.shutdownNow()
    }
}
