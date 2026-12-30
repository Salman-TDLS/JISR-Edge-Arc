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
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Icon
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
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowManager.LayoutParams as WindowParams
import android.widget.Toast
import java.util.function.Consumer
import kotlin.math.roundToInt

/** One window for the entire lifetime of a gesture, including the first swipe. */
class ArcService : Service(), ArcHost {
    companion object {
        private const val TAG = "ArcService"
        private const val CHANNEL = "edge_handle"
        private const val NOTIFICATION = 18
        private const val STOP = "com.jisrstudio.edgearc.STOP"

        @Volatile var running = false
            private set
        @Volatile var starting = false
            private set

        // Started from a visible activation or an explicitly enabled boot recovery.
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
    private var root: ArcView? = null
    private var guard: BankGuard? = null
    private var manualResume = false
    private var expanded = false
    private var acquiredFocus = false
    private var blurEnabled = false
    private var rotation = -1
    private var screenHeight = 0
    private var arcMargin = 0
    private var handleWidth = 0
    private var handleHeight = 0
    private val safe = Rect()

    override fun onBind(intent: Intent): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            disable()
            return START_NOT_STICKY
        }
        try {
            promote()
            running = true
            starting = false
            if (!store.prefs.enabled || !Settings.canDrawOverlays(this) ||
                (intent == null && !HandleRecovery.canResume(this))) {
                disable()
                return START_NOT_STICKY
            }
            if (root == null) attach()
            return START_STICKY
        } catch (error: RuntimeException) {
            fail(error)
            return START_NOT_STICKY
        }
    }

    private fun promote() {
        requireNotNull(getSystemService(NotificationManager::class.java)).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.service_channel), NotificationManager.IMPORTANCE_LOW)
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
        val stop = PendingIntent.getService(this, 1,
            Intent(this, ArcService::class.java).setAction(STOP), flags)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_status)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(if (manualResume) R.string.ui_bank_paused else R.string.service_active))
            .setContentIntent(settings)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(Notification.Action.Builder(
                Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                getString(R.string.service_stop), stop).build())
            .build()
    }

    private fun applyVisibility(hidden: Boolean, paused: Boolean) {
        val view = root ?: return
        val visibility = if (hidden) View.GONE else View.VISIBLE
        if (view.visibility != visibility) {
            view.visibility = visibility
            if (hidden) view.reset()
        }
        if (manualResume != paused) {
            manualResume = paused
            runCatching { getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION, notification()) }
        }
    }

    private fun attach() {
        val display = requireNotNull(displays.getDisplay(Display.DEFAULT_DISPLAY))
        val context = createWindowContext(display, WindowParams.TYPE_APPLICATION_OVERLAY, null)
        windows = requireNotNull(context.getSystemService(WindowManager::class.java))
        blurEnabled = windows.isCrossWindowBlurEnabled
        params = WindowParams(1, 1, WindowParams.TYPE_APPLICATION_OVERLAY, 0, PixelFormat.TRANSLUCENT).apply {
            setTitle(getString(R.string.app_name))
            gravity = Gravity.TOP or Gravity.LEFT // Physical edges also in RTL.
            setFitInsetsTypes(0)
            layoutInDisplayCutoutMode = WindowParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            softInputMode = WindowParams.SOFT_INPUT_ADJUST_NOTHING
        }
        val view = ArcView(context, this)
        root = view
        readBounds(view, display)
        view.visibility = View.GONE
        guard = BankGuard(this, store, ::applyVisibility).also { it.update(unlocked()) }
        configure(view, store.prefs.left, store.prefs.height)
        view.viewTreeObserver.addOnWindowFocusChangeListener(focusChanges)
        windows.addView(view, params)

        windows.addCrossWindowBlurEnabledListener(mainExecutor, blurChanges)
        displays.registerDisplayListener(displayChanges, main)
        appOps.startWatchingMode(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, packageName, accessChanges)
        appOps.startWatchingMode(AppOpsManager.OPSTR_GET_USAGE_STATS, packageName, accessChanges)
        val actions = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenChanges, actions, RECEIVER_NOT_EXPORTED)
        else registerReceiver(screenChanges, actions)
        store.observe(storeChanges)
    }

    private fun readBounds(view: ArcView, display: Display) {
        rotation = display.rotation
        val metrics = windows.currentWindowMetrics
        screenHeight = metrics.bounds.height()
        val bars = metrics.windowInsets.getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or
                WindowInsets.Type.mandatorySystemGestures()
        )
        safe.set(bars.left, bars.top, metrics.bounds.width() - bars.right, screenHeight - bars.bottom)
        val density = view.resources.displayMetrics.density
        handleWidth = (20 * density).roundToInt()
        handleHeight = (76 * density).roundToInt()
        arcMargin = minOf(safe.height() / 2, (192 * density).roundToInt())
    }

    // No display or permission queries on the vertical drag path.
    private fun configure(view: ArcView, left: Boolean, fraction: Float) {
        val edge = if (left) safe.left else safe.right - handleWidth
        val centerY = (fraction.coerceIn(.38f, .66f) * screenHeight).roundToInt()
            .coerceIn(safe.top + arcMargin, safe.bottom - arcMargin)
        val top = centerY - handleHeight / 2
        val blur = expanded && blurEnabled
        params.apply {
            width = if (expanded) MATCH_PARENT else handleWidth
            height = if (expanded) MATCH_PARENT else handleHeight
            x = if (expanded) 0 else edge
            y = if (expanded) 0 else top
            flags = WindowParams.FLAG_LAYOUT_IN_SCREEN or WindowParams.FLAG_HARDWARE_ACCELERATED
            flags = flags or if (expanded) {
                WindowParams.FLAG_DIM_BEHIND or WindowParams.FLAG_ALT_FOCUSABLE_IM
            } else {
                WindowParams.FLAG_NOT_FOCUSABLE or WindowParams.FLAG_NOT_TOUCH_MODAL
            }
            if (blur) flags = flags or WindowParams.FLAG_BLUR_BEHIND
            setBlurBehindRadius(if (blur) 20 else 0)
            dimAmount = when {
                !expanded -> 0f
                blur -> .13f
                else -> .32f
            }
        }
        // Exclusions are local to the view. Never reserve the rest of the edge.
        val exclusion = Rect(0, 0, handleWidth, handleHeight)
        if (expanded) exclusion.offset(edge, top)
        view.systemGestureExclusionRects = listOf(exclusion)
    }

    private fun resize(left: Boolean = store.prefs.left, height: Float = store.prefs.height) {
        val view = root ?: return
        try {
            configure(view, left, height)
            windows.updateViewLayout(view, params)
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
        expanded = true
        acquiredFocus = false
        resize()
    }

    override fun collapse() {
        if (!expanded) return
        expanded = false
        acquiredFocus = false
        resize()
    }

    private fun unlocked() = power.isInteractive && !keyguard.isKeyguardLocked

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
        val protect = store.prefs.hideBanking &&
            BankApps.matches(item.id.substringBefore('/'), item.label)
        if (protect) guard?.launchingBank(System.currentTimeMillis())
        var launched = false
        try {
            launched = store.launch(item)
            launched
        } finally {
            if (protect && !launched) guard?.launchFailed()
        }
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

    private val blurChanges = Consumer<Boolean> { enabled ->
        if (blurEnabled != enabled) {
            blurEnabled = enabled
            if (expanded) resize()
        }
    }

    private val storeChanges: () -> Unit = {
        if (!store.prefs.enabled) disable()
        else {
            guard?.update(unlocked())
            root?.refresh()
            if (!expanded) resize()
        }
    }

    private val accessChanges = AppOpsManager.OnOpChangedListener { _, changedPackage ->
        if (changedPackage == packageName) main.post {
            if (root == null) return@post
            if (!Settings.canDrawOverlays(this)) disable() else guard?.update(unlocked())
        }
    }

    private val screenChanges = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!Settings.canDrawOverlays(context)) disable()
            else guard?.update(intent.action != Intent.ACTION_SCREEN_OFF && unlocked())
        }
    }

    private val displayChanges = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY && root != null) disable()
        }
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY && displays.getDisplay(displayId)?.rotation != rotation) {
                updateDisplay()
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateDisplay()
    }

    private fun updateDisplay() {
        val view = root ?: return
        try {
            readBounds(view, requireNotNull(displays.getDisplay(Display.DEFAULT_DISPLAY)))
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
        running = false
        starting = false
        guard?.close()
        guard = null
        manualResume = false
        val view = root ?: return
        root = null
        expanded = false
        main.removeCallbacksAndMessages(null)
        store.unobserve(storeChanges)
        // Registration may have failed partway through attach().
        runCatching { unregisterReceiver(screenChanges) }
        runCatching { appOps.stopWatchingMode(accessChanges) }
        runCatching { displays.unregisterDisplayListener(displayChanges) }
        runCatching { windows.removeCrossWindowBlurEnabledListener(blurChanges) }
        runCatching { view.viewTreeObserver.removeOnWindowFocusChangeListener(focusChanges) }
        runCatching { view.dispose() }
        runCatching { windows.removeViewImmediate(view) }
    }

    override fun onDestroy() {
        detach()
        super.onDestroy()
    }
}
