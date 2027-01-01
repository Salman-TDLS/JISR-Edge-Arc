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

private fun ForegroundApp.isBank(catalog: List<Entry>): Boolean {
    if (BankApps.matches(name)) return true
    val label = catalog.firstOrNull { it.id.substringBefore('/') == name }?.label ?: return false
    return BankApps.matches(name, label)
}

/** Screen changes hide the handle temporarily. A bank match ends the service. */
internal class BankGuard(
    private val context: Context,
    private val store: Store,
    private val stopForBank: () -> Unit,
    private val visibility: (hidden: Boolean) -> Unit
) {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var watching = false
    private var generation = 0
    private var since = 0L
    private var startedAt = 0L
    private var checking = false
    private var unlocked = false
    private var last: ForegroundApp? = null
    private var catalog = store.choices
    private val poll = Runnable { checkForeground() }

    fun update(screenActive: Boolean) {
        unlocked = screenActive
        val canCheck = store.prefs.hideBanking && !store.settingsVisible &&
            screenActive && context.hasUsageAccess()
        if (watching != canCheck) {
            watching = canCheck
            generation++
            main.removeCallbacks(poll)
            checking = canCheck
            last = null
            if (canCheck) {
                startedAt = System.currentTimeMillis()
                since = (startedAt - 15 * 60_000L).coerceAtLeast(0)
                checkForeground()
            }
        }
        // A localized app label can finish loading after the first usage event.
        if (catalog !== store.choices) {
            catalog = store.choices
            if (watching && last?.isBank(catalog) == true) return stopForBank()
        }
        visibility(!unlocked || checking)
    }

    private fun checkForeground() {
        if (!watching) return
        val current = generation
        val now = System.currentTimeMillis()
        if (now < startedAt) startedAt = now
        val from = if (since in 0..now) since else (now - 60_000L).coerceAtLeast(0)
        val start = startedAt
        val apps = store.choices
        worker.execute {
            val foreground = try {
                checkNotNull(context.getSystemService(UsageStatsManager::class.java))
                    .resumeToCheck(from, now, start, apps)
            } catch (_: RuntimeException) {
                main.post {
                    if (!watching || generation != current) return@post
                    if (!context.hasUsageAccess()) update(unlocked)
                    else {
                        checking = true
                        visibility(true)
                        main.postDelayed(poll, 2000L)
                    }
                }
                return@execute
            }
            main.post {
                if (!watching || generation != current) return@post
                since = (now - 3000L).coerceAtLeast(0)
                if (foreground != null && foreground != last) {
                    if (foreground.isBank(store.choices)) {
                        stopForBank()
                        return@post
                    }
                    last = foreground
                }
                checking = false
                visibility(!unlocked)
                main.postDelayed(poll, 350L)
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
