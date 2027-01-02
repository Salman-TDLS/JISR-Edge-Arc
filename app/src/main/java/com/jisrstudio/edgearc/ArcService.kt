package com.jisrstudio.edgearc

import android.app.AppOpsManager
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.database.ContentObserver
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowManager.LayoutParams as WindowParams
import android.widget.Toast
import kotlin.math.roundToInt

/** One window for the entire lifetime of a gesture, including the first swipe. */
class ArcService : Service(), ArcHost {
    companion object {
        private const val TAG = "ArcService"
        internal const val CHANNEL = "edge_handle"
        private const val NOTIFICATION = 18

        @Volatile var running = false
            private set
        @Volatile var starting = false
            private set

        // The shortcut and this service share the app process and its main looper.
        // A posted service command would allow the bank to open before removal.
        private var current: ArcService? = null

        internal fun beginIlaLaunch(context: Context): Boolean {
            val service = current
            if (service != null) return service.beforeBank(IlaShortcut.PACKAGE_NAME)
            // Don't start Edge Arc just to pause it. Cancel a pending sticky
            // recovery if there is no live service to monitor this launch.
            if (starting || context.arcPreferences().getBoolean("enabled", false)) stop(context)
            return true
        }

        internal fun cancelIlaLaunch() {
            current?.guard?.cancelLaunch()
        }

        // Started from a visible activity, a tile tap or opted-in boot recovery.
        fun start(context: Context) {
            if (starting || running) return
            starting = true
            try {
                check(Settings.canDrawOverlays(context))
                checkNotNull(context.startForegroundService(Intent(context, ArcService::class.java)))
            } catch (error: RuntimeException) {
                starting = false
                Log.w(TAG, "Could not request the edge handle", error)
                Store.get(context).update { it.copy(enabled = false) }
                Toast.makeText(context, R.string.service_failed, Toast.LENGTH_LONG).show()
            }
        }

        fun stop(context: Context) {
            Store.get(context).update { it.copy(enabled = false) }
            // A pending foreground start must still reach startForeground. The
            // service rechecks the preference before creating a window.
            if (!starting) context.stopService(Intent(context, ArcService::class.java))
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private val store by lazy { Store.get(this) }
    private val displays by lazy { requireNotNull(getSystemService(DisplayManager::class.java)) }
    private val appOps by lazy { requireNotNull(getSystemService(AppOpsManager::class.java)) }
    private val power by lazy { requireNotNull(getSystemService(PowerManager::class.java)) }
    private val keyguard by lazy { requireNotNull(getSystemService(KeyguardManager::class.java)) }
    private lateinit var windows: WindowManager
    private lateinit var params: WindowParams
    private var shortEdge = 0
    private var root: ArcView? = null
    private var windowAdded = false
    private var guard: BankGuard? = null
    private var expanded = false
    private var acquiredFocus = false
    private lateinit var panel: Window
    private val decor get() = panel.decorView
    private val blurMotion = BlurMotion(::applyBlurFrame)
    private var dismissing = false
    private var samsungBlur: SamsungBlur? = null
    private var rotation = -1
    private var screenHeight = 0
    private var arcMargin = 0
    private var handleWidth = 0
    private var handleHeight = 0
    private val safe = Rect()
    private val search = HandleSearch()
    private var displayState = Display.STATE_UNKNOWN
    private val unlock = HandleUnlock(main, ::unlocked, ::updateProtection)

    override fun onBind(intent: Intent): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            promote()
            running = true
            starting = false
            if (!store.prefs.enabled || !Settings.canDrawOverlays(this) ||
                (intent == null && !HandleRecovery.canResume(this))) {
                disable()
                return START_NOT_STICKY
            }
            current = this
            if (root == null) attach()
            return START_STICKY
        } catch (error: RuntimeException) {
            fail(error)
            return START_NOT_STICKY
        }
    }

    // Android requires a valid foreground notification even without permission
    // to show it in the drawer. Keep the same channel so existing choices survive.
    private fun promote() {
        requireNotNull(getSystemService(NotificationManager::class.java)).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.service_channel), NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
        )
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION, notification())
        }
    }

    private fun notification(): Notification {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val settings = PendingIntent.getActivity(this, 0, Intent(this, ArcActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP), flags)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_status)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.service_active))
            .setContentIntent(settings)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun applyVisibility(hidden: Boolean) {
        val view = root ?: return
        if (!hidden && !windowAdded) {
            // A lock event or permission change can race with the worker result.
            if (!unlock.active || !unlocked()) return
            if (!store.prefs.enabled || !Settings.canDrawOverlays(this)) return disable()
            try {
                val display = requireNotNull(displays.getDisplay(Display.DEFAULT_DISPLAY))
                readBounds(view, display)
                view.refresh()
                configure(view, store.prefs.left, store.prefs.height)
                view.viewTreeObserver.addOnWindowFocusChangeListener(focusChanges)
                windows.addView(decor, params)
                windowAdded = true
            } catch (error: RuntimeException) {
                fail(error)
                return
            }
        }
        val visibility = if (hidden) View.GONE else View.VISIBLE
        if (view.visibility != visibility) {
            // BankGuard alone decides when the overlay may reappear. While it was
            // GONE we might have missed rotation, keyboard dismissal, or both.
            if (!hidden && view.isAttachedToWindow) {
                displays.getDisplay(Display.DEFAULT_DISPLAY)?.let { readBounds(view, it) }
                search.clearKeyboard()
                refreshHandle(view)
            }
            decor.visibility = visibility
            view.visibility = visibility
            if (hidden) view.reset()
            else if (view.isAttachedToWindow) view.requestApplyInsets()
        }
    }

    private fun removeForBank(): Boolean {
        val view = root ?: return false
        if (!windowAdded) return !view.isAttachedToWindow && !decor.isAttachedToWindow
        return try {
            decor.visibility = View.GONE
            view.visibility = View.GONE
            view.reset()
            view.viewTreeObserver.removeOnWindowFocusChangeListener(focusChanges)
            windows.removeViewImmediate(decor)
            windowAdded = false
            !view.isAttachedToWindow && !decor.isAttachedToWindow && decor.parent == null
        } catch (error: RuntimeException) {
            Log.w(TAG, "Could not remove the edge handle", error)
            false
        }
    }

    private fun beforeBank(pkg: String): Boolean {
        val view = root ?: return false
        if (!store.prefs.hideBanking || !hasUsageAccess()) {
            // No trustworthy exit signal. Keep the full-stop fallback.
            disable()
            return !view.isAttachedToWindow && !decor.isAttachedToWindow && decor.parent == null
        }
        return guard?.pause(pkg, System.currentTimeMillis(), direct = true) == true
    }

    private fun attach() {
        val display = requireNotNull(displays.getDisplay(Display.DEFAULT_DISPLAY))
        val context = createWindowContext(display, WindowParams.TYPE_APPLICATION_OVERLAY, null)
        windows = requireNotNull(context.getSystemService(WindowManager::class.java))
        val view = ArcView(context, this)
        panel = PanelWindow.create(view)
        params = panel.attributes.apply {
            format = PixelFormat.TRANSLUCENT
            windowAnimations = 0
            setTitle(getString(R.string.app_name))
            gravity = Gravity.TOP or Gravity.LEFT // Physical edges also in RTL.
            setFitInsetsTypes(0)
            layoutInDisplayCutoutMode = WindowParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            softInputMode = WindowParams.SOFT_INPUT_ADJUST_NOTHING
        }
        root = view
        samsungBlur = SamsungBlur.forPanel(view)
        if (samsungBlur != null) {
            // Some versions of One UI restrict observation of these preferences.
            // We also read them on each open, outside the animation loop.
            runCatching {
                contentResolver.registerContentObserver(
                    Settings.System.getUriFor("accessibility_reduce_transparency"), false, blurChanges)
            }
            runCatching {
                contentResolver.registerContentObserver(
                    Settings.Global.getUriFor("disable_window_blurs"), false, blurChanges)
            }
        }
        displayState = display.state
        readBounds(view, display)
        decor.visibility = View.GONE
        view.visibility = View.GONE
        guard = BankGuard(this, store, ::disable, ::removeForBank, ::applyVisibility)
        configure(view, store.prefs.left, store.prefs.height)
        decor.setOnApplyWindowInsetsListener { _, insets ->
            // Do not resize the window from inside an insets/layout callback.
            if (view.visibility == View.VISIBLE && search.update(insets)) main.post {
                if (root === view && view.visibility == View.VISIBLE && !expanded &&
                    search.hideHandle(store.searchActive) != search.hidden) {
                    refreshHandle(view)
                }
            }
            insets
        }
        // Add the window only after the initial protection check succeeds.
        displays.registerDisplayListener(displayChanges, main)
        appOps.startWatchingMode(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, packageName, accessChanges)
        appOps.startWatchingMode(AppOpsManager.OPSTR_GET_USAGE_STATS, packageName, accessChanges)
        val actions = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenChanges, actions, RECEIVER_NOT_EXPORTED)
        else registerReceiver(screenChanges, actions)
        store.observe(storeChanges)
        if (displayState == Display.STATE_ON || power.isInteractive) unlock.wake()
        else unlock.sleep()
    }

    private fun readBounds(view: ArcView, display: Display) {
        rotation = display.rotation
        val metrics = windows.currentWindowMetrics
        search.update(metrics.windowInsets)
        screenHeight = metrics.bounds.height()
        shortEdge = minOf(metrics.bounds.width(), screenHeight)
        val bars = metrics.windowInsets.getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or
                WindowInsets.Type.mandatorySystemGestures()
        )
        safe.set(bars.left, bars.top, metrics.bounds.width() - bars.right, screenHeight - bars.bottom)
        val density = view.resources.displayMetrics.density
        handleWidth = (PanelWindow.HANDLE_WIDTH * density).roundToInt()
        handleHeight = (PanelWindow.HANDLE_HEIGHT * density).roundToInt()
        arcMargin = minOf(safe.height() / 2, (192 * density).roundToInt())
    }

    // No display or permission queries on the vertical drag path.
    private fun configure(view: ArcView, left: Boolean, fraction: Float) {
        val edge = if (left) safe.left else safe.right - handleWidth
        val centerY = (fraction.coerceIn(.38f, .66f) * screenHeight).roundToInt()
            .coerceIn(safe.top + arcMargin, safe.bottom - arcMargin)
        val top = centerY - handleHeight / 2
        params.apply {
            width = if (expanded) MATCH_PARENT else handleWidth
            height = if (expanded) MATCH_PARENT else handleHeight
            x = if (expanded) 0 else edge
            y = if (expanded) 0 else top
        }
        PanelWindow.configure(params, expanded)
        updateBlur()
        // Exclusions are local to the view. Never reserve the rest of the edge.
        val exclusion = Rect(0, 0, handleWidth, handleHeight)
        if (expanded) exclusion.offset(edge, top)
        val retreating = view.hideTab(!expanded && search.hideHandle(store.searchActive)) {
            // Only the final frame needs another WindowManager call. Never
            // revive a detached view, or hide a panel that has already reopened.
            if (root === view && !expanded && search.hidden) resize()
        }
        search.applyTo(view, params, exclusion, expanded, store.searchActive, retreating)
    }

    private fun refreshHandle(view: ArcView) {
        // Cancel any queued long press before the touch target disappears.
        if (search.hideHandle(store.searchActive) && !search.hidden) view.reset()
        resize()
    }

    private fun resize(left: Boolean = store.prefs.left, height: Float = store.prefs.height) {
        val view = root ?: return
        if (!windowAdded) return
        try {
            configure(view, left, height)
            windows.updateViewLayout(decor, params)
        } catch (error: RuntimeException) {
            // Unwind the current input event before detaching the root.
            main.post { if (root === view) fail(error) }
        }
    }

    override fun position(left: Boolean, height: Float) {
        if (!expanded) resize(left, height)
    }

    override fun expand() {
        if (expanded || root == null) return
        dismissing = false
        blurMotion.open(canBlur())
        expanded = true
        acquiredFocus = false
        resize()
    }

    override fun collapse() {
        if (!expanded) return
        expanded = false
        blurMotion.reset()
        acquiredFocus = false
        resize()
    }

    private fun canBlur(): Boolean {
        if (power.isPowerSaveMode) return false
        if (samsungBlur == null) return true // Android enforces its own policy for public blur.
        val reduced = runCatching {
            Settings.System.getInt(contentResolver, "accessibility_reduce_transparency", 0)
        }.getOrDefault(0)
        val disabled = runCatching {
            Settings.Global.getInt(contentResolver, "disable_window_blurs", 0)
        }.getOrDefault(0)
        return reduced == 0 && disabled == 0
    }

    private val blurChanges = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) = refreshBlurPolicy()
    }

    private fun refreshBlurPolicy() {
        if (!expanded || root == null) return
        val allowed = canBlur()
        if (!allowed) blurMotion.reset()
        else if (!dismissing && blurMotion.strength == 0f) blurMotion.open(true)
        applyBlurFrame()
    }

    private fun updateBlur() {
        PanelWindow.applyBlur(params, expanded, shortEdge, blurMotion.strength, samsungBlur)
    }

    override fun setDismissProgress(progress: Float) {
        if (!expanded || !windowAdded || root == null) return
        dismissing = true
        blurMotion.dismiss(progress)
    }

    private fun applyBlurFrame() {
        if (!expanded || !windowAdded || root == null) return
        // One UI draws its own layer. Only relayout when Android’s radius changes.
        val previous = params.blurBehindRadius
        updateBlur()
        if (previous != params.blurBehindRadius) {
            try {
                windows.updateViewLayout(decor, params)
            } catch (error: RuntimeException) {
                Log.w(TAG, "Could not animate the panel blur", error)
            }
        }
    }

    private fun unlocked() = power.isInteractive && !keyguard.isKeyguardLocked &&
        displays.getDisplay(Display.DEFAULT_DISPLAY)?.state == Display.STATE_ON

    private fun updateProtection(active: Boolean) {
        if (root == null) return
        if (!store.prefs.enabled || (active && !Settings.canDrawOverlays(this))) {
            disable()
            return
        }
        guard?.update(active)
    }

    private fun selected(action: () -> Boolean) {
        if (root?.visibility != View.VISIBLE || !unlocked()) return
        if (!store.prefs.enabled || !Settings.canDrawOverlays(this)) {
            disable()
            return
        }
        val opened = try { action() } catch (error: RuntimeException) {
            Log.w(TAG, "Could not open selection", error)
            false
        }
        if (!opened) Toast.makeText(this, R.string.service_unavailable, Toast.LENGTH_SHORT).show()
    }

    override fun launch(item: Entry) = selected {
        if (!store.prefs.hideBanking || !BankApps.matches(item.id.substringBefore('/'), item.label)) {
            return@selected store.launch(item)
        }
        // Finish the input event before removing its window.
        val view = root ?: return@selected false
        main.post {
            if (root !== view || !unlocked()) return@post
            if (!beforeBank(item.id.substringBefore('/'))) {
                Toast.makeText(this, R.string.ila_pause_failed, Toast.LENGTH_LONG).show()
            } else if (!store.launch(item)) {
                guard?.cancelLaunch()
                Toast.makeText(this, R.string.bank_open_from_home, Toast.LENGTH_LONG).show()
            }
        }
        true
    }

    override fun info(item: Entry) = selected { store.appInfo(item) }
    override fun openManager() = selected {
        startActivity(Intent(this, ArcActivity::class.java).putExtra("manage", true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        true
    }

    private val focusChanges = ViewTreeObserver.OnWindowFocusChangeListener { focused ->
        if (expanded) {
            if (focused) acquiredFocus = true
            else if (acquiredFocus) root?.reset()
        }
    }

    private val storeChanges: () -> Unit = {
        if (!store.prefs.enabled) disable()
        else {
            unlock.refresh()
            root?.refresh()
            if (!expanded) root?.let(::refreshHandle)
        }
    }

    private val accessChanges = AppOpsManager.OnOpChangedListener { _, changedPackage ->
        if (changedPackage == packageName) main.post {
            if (root == null) return@post
            unlock.refresh()
        }
    }

    private val screenChanges = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (root == null) return
            when (intent.action) {
                PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> refreshBlurPolicy()
                Intent.ACTION_SCREEN_OFF -> unlock.sleep()
                else -> unlock.wake()
            }
        }
    }

    private val displayChanges = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = onDisplayChanged(displayId)
        override fun onDisplayRemoved(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY && root != null) {
                displayState = Display.STATE_UNKNOWN
                unlock.sleep()
            }
        }
        override fun onDisplayChanged(displayId: Int) {
            if (displayId != Display.DEFAULT_DISPLAY || root == null) return
            val display = displays.getDisplay(displayId) ?: return
            val state = display.state
            if (state != displayState) {
                displayState = state
                if (state == Display.STATE_ON) unlock.wake() else unlock.sleep()
            }
            if (display.rotation != rotation) updateDisplay()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateDisplay()
    }

    private fun updateDisplay() {
        val view = root ?: return
        if (!unlock.active || view.visibility != View.VISIBLE) return
        val display = displays.getDisplay(Display.DEFAULT_DISPLAY) ?: return
        try {
            readBounds(view, display)
            view.reset()
            view.refresh()
            resize()
        } catch (error: RuntimeException) {
            fail(error)
        }
    }

    private fun fail(error: RuntimeException) {
        Log.w(TAG, "Edge handle unavailable", error)
        disable()
        Toast.makeText(this, R.string.service_failed, Toast.LENGTH_LONG).show()
    }

    private fun disable() {
        detach()
        store.update { it.copy(enabled = false) }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun detach() {
        if (current === this) current = null
        running = false
        starting = false
        unlock.cancel()
        guard?.close()
        guard = null
        val view = root ?: return
        root = null
        expanded = false
        blurMotion.reset()
        main.removeCallbacksAndMessages(null)
        store.unobserve(storeChanges)
        // Registration may have failed partway through attach().
        runCatching { unregisterReceiver(screenChanges) }
        runCatching { appOps.stopWatchingMode(accessChanges) }
        runCatching { displays.unregisterDisplayListener(displayChanges) }
        if (samsungBlur != null) runCatching { contentResolver.unregisterContentObserver(blurChanges) }
        updateBlur()
        samsungBlur = null
        decor.setOnApplyWindowInsetsListener(null)
        runCatching { view.viewTreeObserver.removeOnWindowFocusChangeListener(focusChanges) }
        runCatching { view.dispose() }
        if (windowAdded) runCatching { windows.removeViewImmediate(decor) }
        windowAdded = false
    }

    override fun onDestroy() {
        detach()
        super.onDestroy()
    }
}
