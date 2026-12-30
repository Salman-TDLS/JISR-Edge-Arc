package com.jisrstudio.edgearc

import android.content.BroadcastReceiver
import android.content.ComponentCallbacks
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import org.json.JSONArray
import java.util.Collections
import java.util.concurrent.Executors

internal fun Context.arcPreferences() = getSharedPreferences("edge_arc", Context.MODE_PRIVATE)

/** Null children denote an app. Only the live launcher catalog has a child list. */
data class Entry(
    val id: String,
    val label: String,
    val icon: Drawable,
    val children: List<Entry>? = null,
    val available: Boolean = true
)

/**
 * One main-thread state owner shared by the activity and overlay. Inventory, labels and
 * icons stay in memory. Preferences include the last explicit activation time and boot.
 */
class Store private constructor(private val app: Context) {
    companion object {
        const val ALL = "@all"
        private var instance: Store? = null

        @Synchronized
        fun get(context: Context): Store {
            val application = context.applicationContext
            return instance?.takeIf { it.app === application }
                ?: Store(application).also { instance = it }
        }
    }

    private val disk = app.arcPreferences()
    private val handler = Handler(Looper.getMainLooper())
    private val listeners = linkedSetOf<() -> Unit>()
    private val catalog = AppCatalog(app)
    private val worker = Executors.newSingleThreadExecutor { work ->
        Thread(work, "EdgeArc-apps").apply { isDaemon = true }
    }
    private var refreshing = false
    private var refreshAgain = false
    private val dirty = mutableSetOf<String>()
    private var previous: List<String>? = null
    val canUndo: Boolean get() = previous != null

    var prefs: Prefs = restore()
        private set

    var choices: List<Entry> = listOf(catalog.allApps(emptyList()))
        private set
    private var byId = choices.associateBy { it.id }

    fun entry(id: String): Entry = byId[id] ?: catalog.unavailable(id)

    fun observe(listener: () -> Unit) { listeners.add(listener) }
    fun unobserve(listener: () -> Unit) { listeners.remove(listener) }

    // Recheck Android settings after returning from a system permission panel.
    var settingsVisible = false
        private set

    fun settingsVisibility(visible: Boolean) {
        settingsVisible = visible
        notifyListeners()
    }

    private fun notifyListeners() {
        for (callback in listeners.toList()) if (callback in listeners) callback()
    }

    private fun restore(): Prefs {
        val saved = disk.all
        fun flag(key: String, default: Boolean) = saved[key] as? Boolean ?: default
        val raw = saved["pins"] as? String
        val pins = if (raw == null) listOf(ALL) else runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).map { array.getString(it) }
                .filter { isPin(it) }.distinct().take(PinOrder.LIMIT)
        }.getOrDefault(emptyList())
        val height = (saved["height"] as? Float)?.takeIf { it.isFinite() } ?: .56f
        return Prefs(
            setup = flag("setup", false),
            enabled = flag("enabled", false),
            startAfterRestart = flag("startAfterRestart", false),
            hideBanking = flag("hideBanking", true),
            swipe = flag("swipe", true),
            circle = flag("circle", true),
            panel = flag("panel", true),
            line = flag("line", true),
            names = flag("names", true),
            left = flag("left", false),
            height = height.coerceIn(.38f, .66f),
            pins = Collections.unmodifiableList(pins)
        )
    }

    private fun isPin(id: String): Boolean {
        if (id == ALL) return true
        val component = ComponentName.unflattenFromString(id) ?: return false
        return component.packageName.isNotBlank() && component.packageName != app.packageName &&
            component.className.isNotBlank() && component.flattenToString() == id
    }

    fun update(transform: (Prefs) -> Prefs) = commit(transform(prefs), remember = true)

    private fun commit(candidate: Prefs, remember: Boolean) {
        if (!PinOrder.valid(candidate.pins) || !candidate.pins.all(::isPin)) return
        val next = candidate.copy(
            height = candidate.height.takeIf { it.isFinite() }?.coerceIn(.38f, .66f) ?: prefs.height,
            pins = Collections.unmodifiableList(candidate.pins.toList())
        )
        if (next == prefs) return
        if (next.pins != prefs.pins) previous = if (remember) prefs.pins else null
        val edit = disk.edit().putInt("version", 2)
            .putBoolean("setup", next.setup).putBoolean("enabled", next.enabled)
            .putBoolean("startAfterRestart", next.startAfterRestart)
            .putBoolean("hideBanking", next.hideBanking)
            .putBoolean("swipe", next.swipe).putBoolean("circle", next.circle)
            .putBoolean("panel", next.panel).putBoolean("line", next.line)
            .putBoolean("names", next.names).putBoolean("left", next.left)
            .putFloat("height", next.height).putString("pins", JSONArray(next.pins).toString())
        // A change to an unrelated setting must never clear an Android Task Manager stop.
        if (next.enabled && !prefs.enabled) edit.putLong("enabledAt", System.currentTimeMillis())
        if (next.enabled && (!prefs.enabled || next.startAfterRestart != prefs.startAfterRestart)) {
            edit.putInt("enabledBoot", HandleRecovery.bootCount(app))
        }
        if (!next.enabled) edit.remove("enabledAt").remove("enabledBoot")
        if (!next.enabled || !next.hideBanking) edit.remove("pausedBoot")
        edit.apply()
        prefs = next
        notifyListeners()
    }

    fun setPins(pins: List<String>) = update { it.copy(pins = pins) }
    fun move(from: Int, to: Int) = setPins(PinOrder.move(prefs.pins, from, to))
    fun remove(index: Int) = setPins(PinOrder.remove(prefs.pins, index))

    fun undo() {
        val pins = previous ?: return
        commit(prefs.copy(pins = pins), remember = false)
    }

    /** Coalesce bursts from package replacement. Never publish a stale in-flight scan. */
    fun refresh() {
        if (refreshing) {
            refreshAgain = true
            return
        }
        refreshing = true
        val invalidated = dirty.toSet()
        dirty.clear()
        worker.execute {
            val loaded = try { catalog.scan(invalidated) } catch (_: RuntimeException) { null }
            handler.post {
                refreshing = false
                if (refreshAgain) {
                    refreshAgain = false
                    if (loaded == null) dirty.addAll(invalidated)
                    refresh()
                } else if (loaded != null && loaded != choices) {
                    choices = loaded
                    byId = loaded.associateBy { it.id }
                    notifyListeners()
                }
            }
        }
    }

    /** Recheck membership and visibility immediately before the explicit user launch. */
    fun launch(entry: Entry): Boolean = open(entry, false)
    fun appInfo(entry: Entry): Boolean = open(entry, true)

    private fun open(entry: Entry, details: Boolean): Boolean {
        if (!entry.available || entry.children != null || byId[entry.id] == null) return false
        val component = ComponentName.unflattenFromString(entry.id) ?: return false
        try {
            val eligible = app.launchableActivities(component.packageName).any {
                it.activityInfo.packageName == component.packageName &&
                    it.activityInfo.name == component.className
            }
            if (!eligible) {
                refresh()
                return false
            }
            val intent = if (details) {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", component.packageName, null))
            } else {
                Intent.makeMainActivity(component).addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            }
            app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return true
        } catch (_: RuntimeException) {
            refresh()
            return false
        }
    }

    // These application-context observers have the same lifetime as this singleton.
    private val changes = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            intent.data?.schemeSpecificPart?.let { dirty.add(it) }
            refresh()
        }
    }

    @Suppress("UnspecifiedRegisterReceiverFlag")
    private fun subscribe(filter: IntentFilter) {
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(changes, filter, Context.RECEIVER_NOT_EXPORTED)
        else app.registerReceiver(changes, filter)
    }

    init {
        subscribe(IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        })
        subscribe(IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGES_SUSPENDED)
            addAction(Intent.ACTION_PACKAGES_UNSUSPENDED)
            addAction(Intent.ACTION_EXTERNAL_APPLICATIONS_AVAILABLE)
            addAction(Intent.ACTION_EXTERNAL_APPLICATIONS_UNAVAILABLE)
        })
        app.registerComponentCallbacks(object : ComponentCallbacks {
            override fun onConfigurationChanged(newConfig: Configuration) { refresh() }
            override fun onLowMemory() = Unit
        })
        refresh()
    }
}
