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

/** Null children denote an app. An empty list denotes a folder with no available apps. */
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
    private val folders = FolderStore(disk, ::isApp)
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

    // Only remember focus tokens, never query text or views. A paused activity
    // must not suppress the handle while another app is in front.
    private val fields = mutableSetOf<Any>()
    internal val searchActive get() = settingsVisible && fields.isNotEmpty()

    internal fun editing(token: Any, active: Boolean) {
        val before = searchActive
        if (active) fields.add(token) else fields.remove(token)
        if (before != searchActive) notifyListeners()
    }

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
            windowBlur = flag("windowBlur", false),
            blurPercent = (saved["blurPercent"] as? Int ?: 50).coerceIn(0, 100),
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

    private fun isPin(id: String) = id == ALL || folders.knows(id) || isApp(id)

    private fun isApp(id: String): Boolean {
        if (id.startsWith("@")) return false
        val component = ComponentName.unflattenFromString(id) ?: return false
        return component.packageName.isNotBlank() && component.packageName != app.packageName &&
            component.className.isNotBlank() && component.flattenToString() == id
    }

    fun update(transform: (Prefs) -> Prefs) = commit(transform(prefs), remember = true)

    private fun commit(candidate: Prefs, remember: Boolean) {
        if (!PinOrder.valid(candidate.pins) || !candidate.pins.all(::isPin)) return
        val next = candidate.copy(
            blurPercent = candidate.blurPercent.coerceIn(0, 100),
            height = candidate.height.takeIf { it.isFinite() }?.coerceIn(.38f, .66f) ?: prefs.height,
            pins = Collections.unmodifiableList(candidate.pins.toList())
        )
        if (next == prefs) return
        if (next.pins != prefs.pins) previous = if (remember) prefs.pins else null
        val edit = disk.edit().putInt("version", 2)
            .putBoolean("setup", next.setup).putBoolean("enabled", next.enabled)
            .putBoolean("startAfterRestart", next.startAfterRestart)
            .putBoolean("hideBanking", next.hideBanking)
            .putInt("blurPercent", next.blurPercent)
            .putBoolean("windowBlur", next.windowBlur)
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
        edit.remove("pausedBoot") // Pre-0.8 builds kept a live service while paused.
        if (!next.enabled) edit.remove("bankPauseBoot")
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

    fun isEditableFolder(id: String) = folders.knows(id) && id in byId
    fun isSuggestedFolder(id: String) = folders.suggested(id) && id in byId

    fun folderMembers(id: String): List<String> =
        folders.members(id) ?: byId[id]?.children.orEmpty().map { it.id }

    fun saveFolder(id: String?, name: String, members: List<String>): String? {
        if (id != null && !isEditableFolder(id)) return null
        val key = folders.save(id, name, members) ?: return null
        val edit = disk.edit()
        folders.writeTo(edit)
        edit.apply()
        rebuildChoices(choices.first())
        notifyListeners()
        return key
    }

    fun deleteFolder(id: String) {
        if (!isEditableFolder(id)) return
        folders.delete(id)
        // Persist removal and unpinning together. Undo must not resurrect a deleted folder.
        if (id in previous.orEmpty() || id in prefs.pins) previous = null
        val edit = disk.edit()
        if (id in prefs.pins) {
            prefs = prefs.copy(pins = Collections.unmodifiableList(prefs.pins - id))
            edit.putString("pins", JSONArray(prefs.pins).toString())
        }
        folders.writeTo(edit)
        edit.apply()
        rebuildChoices(choices.first())
        notifyListeners()
    }

    // The worker returns All apps plus launchable entries. Merge the latest folder edits
    // only after the result reaches the main thread, so scanning cannot overwrite an edit.
    internal fun publishCatalog(loaded: List<Entry>) {
        val all = loaded.first()
        if (choices.first() === all) return
        rebuildChoices(all)
        notifyListeners()
    }

    private fun rebuildChoices(all: Entry) {
        val apps = all.children.orEmpty()
        val installed = apps.associateBy { it.id }
        val retained = (prefs.pins + previous.orEmpty()).toSet()
        val groups = folders.visible(app, apps, retained).map { folder ->
            val children = folder.members.mapNotNull(installed::get)
            // Preserve unchanged icons to avoid resetting unrelated open folders.
            byId[folder.id]?.takeIf { it.label == folder.name && it.children == children }
                ?: catalog.folder(folder.id, folder.name, children)
        }
        choices = Collections.unmodifiableList(listOf(all) + groups + apps)
        byId = choices.associateBy { it.id }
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
                } else if (loaded != null) {
                    publishCatalog(loaded)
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
        rebuildChoices(choices.first())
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
