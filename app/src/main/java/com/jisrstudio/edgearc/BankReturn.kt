package com.jisrstudio.edgearc

import android.app.usage.UsageEvents
import android.app.usage.UsageEventsQuery
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * Lives only while the overlay is removed. A pause is not an exit: a permission
 * prompt, notification or second app in split screen may leave the bank visible.
 * All queries and package lookups here run on BankGuard's single worker.
 */
internal class BankReturn(private val expected: String?, start: Long) {
    private data class Screen(val pkg: String, val kind: String?)
    private class Snapshot {
        var observed = false
        val banks = mutableSetOf<Screen>()
        var front: Screen? = null
        var resumedAt = 0L

        fun copy() = Snapshot().also {
            it.observed = observed
            it.banks.addAll(banks)
            it.front = front
            it.resumedAt = resumedAt
        }
    }

    private var checkpoint = Snapshot()
    private var cursor = start
    private val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)

    @Suppress("DEPRECATION")
    fun candidate(context: Context, catalog: List<Entry>, now: Long): ForegroundApp? {
        if (now < cursor) return null
        val manager = requireNotNull(context.getSystemService(UsageStatsManager::class.java))
        val events = if (Build.VERSION.SDK_INT >= 35) {
            manager.queryEvents(UsageEventsQuery.Builder(cursor, now + 1).setEventTypes(
                UsageEvents.Event.ACTIVITY_RESUMED, UsageEvents.Event.ACTIVITY_PAUSED,
                UsageEvents.Event.ACTIVITY_STOPPED).build())
        } else manager.queryEvents(cursor, now + 1)
        checkNotNull(events)

        // Replay the trailing three seconds to tolerate late events. Keep only
        // the active screens across queries, never a log of a banking session.
        val boundary = maxOf(cursor, now - 3000L)
        val base = checkpoint.copy()
        var recent: Snapshot? = null
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.timeStamp !in cursor..now || event.packageName.isNullOrBlank()) continue
            if (recent == null && event.timeStamp >= boundary) recent = base.copy()
            val state = recent ?: base
            val screen = Screen(event.packageName, event.className)
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    state.front = screen
                    state.resumedAt = event.timeStamp
                    val bank = screen.pkg == expected ||
                        ForegroundApp(screen.pkg, event.timeStamp).isBank(catalog)
                    if (bank) {
                        if (expected == null || screen.pkg == expected) state.observed = true
                        state.banks.add(screen)
                    }
                }
                UsageEvents.Event.ACTIVITY_PAUSED -> if (state.front == screen) state.front = null
                UsageEvents.Event.ACTIVITY_STOPPED -> {
                    if (state.front == screen) state.front = null
                    state.banks.remove(screen)
                }
            }
        }
        cursor = boundary
        checkpoint = base
        val state = recent ?: base
        val screen = state.front ?: return null
        if (!state.observed || state.banks.isNotEmpty()) return null
        val pkg = screen.pkg
        // Skip transient system screens and the shortcut's own handoff.
        if (pkg == "android" || pkg == "com.android.systemui" ||
            pkg.endsWith(".permissioncontroller") || pkg.endsWith(".packageinstaller")) return null
        val app = ForegroundApp(pkg, state.resumedAt)
        if (app.isBank(catalog)) return null
        val ordinary = if (pkg == context.packageName) screen.kind == ArcActivity::class.java.name
            else catalog.any { it.id.substringBefore('/') == pkg && it.available && it.children == null } ||
                context.packageManager.resolveActivity(home, 0)?.activityInfo?.packageName == pkg ||
                context.launchableActivities(pkg).isNotEmpty()
        return app.takeIf { ordinary }
    }
}
