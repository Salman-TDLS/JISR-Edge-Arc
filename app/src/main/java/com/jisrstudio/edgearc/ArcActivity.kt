package com.jisrstudio.edgearc

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.Toast
import android.window.OnBackInvokedDispatcher

/** Setup, settings and the editor live in the same user-visible activity. */
class ArcActivity : Activity() {
    private lateinit var store: Store
    private lateinit var root: FrameLayout
    private var editor: PinEditor? = null
    private var fromOverlay = false
    private var permissionStep = Step.NONE
    private var dialog: AlertDialog? = null
    private var resumed = false

    private enum class Step { NONE, EXPLAIN, OVERLAY, NOTICES, REQUEST, START, USAGE }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        store = Store.get(this)
        window.setDecorFitsSystemWindows(false)
        root = FrameLayout(this).apply {
            setBackgroundColor(Ui.paper)
            setOnApplyWindowInsetsListener { view, insets ->
                val safe = insets.getInsets(WindowInsets.Type.systemBars() or
                    WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
                WindowInsets.CONSUMED
            }
        }
        setContentView(root)
        // Android 12 needs the window decor installed before requesting its insets controller.
        window.insetsController?.apply {
            val light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            setSystemBarsAppearance(light, light)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT
            ) { goBack() }
        }
        permissionStep = state?.getString("step")?.let { Step.valueOf(it) } ?: Step.NONE
        fromOverlay = state?.getBoolean("fromOverlay") ?: intent.getBooleanExtra("manage", false)
        if (store.prefs.setup && (fromOverlay || state?.getBoolean("editing") == true)) {
            edit(state?.getString("query").orEmpty())
        } else {
            fromOverlay = false
            showSettings()
        }
    }

    override fun onNewIntent(newIntent: Intent) {
        super.onNewIntent(newIntent)
        setIntent(newIntent)
        dialog?.dismiss()
        permissionStep = Step.NONE
        fromOverlay = store.prefs.setup && newIntent.getBooleanExtra("manage", false)
        if (fromOverlay) edit() else showSettings()
    }

    override fun onSaveInstanceState(out: Bundle) {
        out.putString("step", permissionStep.name)
        out.putBoolean("editing", editor != null)
        out.putString("query", editor?.query)
        out.putBoolean("fromOverlay", fromOverlay)
        super.onSaveInstanceState(out)
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        store.settingsVisibility(true)
        if (store.prefs.enabled) {
            if (!Settings.canDrawOverlays(this)) disable()
            else if (!ArcService.running && !ArcService.starting) {
                if (HandleRecovery.canResume(this)) ArcService.start(this) else disable()
            }
        }
        store.refresh()
        proceed()
    }

    override fun onPause() {
        resumed = false
        store.settingsVisibility(false)
        editor?.cancelReplacement()
        super.onPause()
    }

    override fun onDestroy() {
        dialog?.dismiss()
        super.onDestroy()
    }

    @Deprecated("Legacy Android 12 back dispatch")
    override fun onBackPressed() = goBack()

    private fun goBack() {
        val current = editor
        if (current == null) finish()
        else if (!current.cancelReplacement()) leaveEditor()
    }

    private fun display(view: View) {
        root.removeAllViews()
        val width = if (resources.configuration.screenWidthDp >= 620) dp(580) else Ui.match
        root.addView(view, FrameLayout.LayoutParams(width, Ui.match, Gravity.CENTER_HORIZONTAL))
    }

    private fun showSettings() {
        editor = null
        if (!store.prefs.setup) {
            display(welcomePage(this, store, { beginEnable() }, {
                store.update { it.copy(setup = true) }
                showSettings()
            }))
        } else {
            display(settingsPage(this, store, {
                if (store.prefs.enabled) disable() else beginEnable()
            }, { edit() }, { finish() }, ::batterySettings, ::requestUsage))
        }
    }

    private fun edit(query: String = "") {
        val panel = PinEditor(this, store, query) { leaveEditor() }
        editor = panel
        display(panel)
        store.refresh()
    }

    private fun leaveEditor() {
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(root.windowToken, 0)
        if (fromOverlay) finish() else showSettings()
    }

    private fun disable() {
        store.update { it.copy(enabled = false) }
        ArcService.stop(this)
    }

    private fun beginEnable() {
        if (permissionStep != Step.NONE) return
        if (!store.prefs.setup) {
            store.update { it.copy(setup = true) }
            showSettings()
        }
        permissionStep = if (Settings.canDrawOverlays(this)) Step.NOTICES else Step.EXPLAIN
        proceed()
    }

    private fun ask(title: Int, message: Int, action: Int, proceed: () -> Unit, defer: () -> Unit) {
        dialog = AlertDialog.Builder(this)
            .setTitle(title).setMessage(message)
            .setPositiveButton(action) { _, _ -> proceed() }
            .setNegativeButton(R.string.ui_later) { _, _ -> defer() }
            .setOnCancelListener { defer() }
            .show()
    }

    // Special access has no reliable result code. Continue only on a fresh
    // onResume with the OS permission present and the activity visible.
    private fun proceed() {
        if (!resumed || isFinishing) return
        when (permissionStep) {
            Step.NONE, Step.REQUEST -> Unit
            Step.EXPLAIN -> {
                if (dialog?.isShowing == true) return
                ask(R.string.ui_permission, R.string.ui_permission_reason, R.string.ui_open_settings, {
                    permissionStep = Step.OVERLAY
                    val target = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.fromParts("package", packageName, null))
                    if (!openSettings(target) && !openSettings(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))) {
                        permissionStep = Step.NONE
                        Toast.makeText(this, R.string.ui_settings_error, Toast.LENGTH_LONG).show()
                    }
                }, { permissionStep = Step.NONE })
            }
            Step.OVERLAY -> {
                if (!Settings.canDrawOverlays(this)) {
                    permissionStep = Step.NONE
                    return
                }
                permissionStep = Step.NOTICES
                proceed()
            }
            Step.NOTICES -> {
                if (Build.VERSION.SDK_INT >= 33 &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                    !getPreferences(MODE_PRIVATE).getBoolean("notifications_explained", false)) {
                    if (dialog?.isShowing == true) return
                    ask(R.string.ui_notice, R.string.ui_notice_reason, R.string.ui_allow, {
                        getPreferences(MODE_PRIVATE).edit().putBoolean("notifications_explained", true).apply()
                        permissionStep = Step.REQUEST
                        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 71)
                    }, {
                        getPreferences(MODE_PRIVATE).edit().putBoolean("notifications_explained", true).apply()
                        requested()
                    })
                } else requested()
            }
            Step.START -> {
                permissionStep = Step.NONE
                if (!Settings.canDrawOverlays(this)) return
                store.update { it.copy(enabled = true) }
                ArcService.start(this)
                if (store.prefs.hideBanking && !hasUsageAccess() &&
                    !getPreferences(MODE_PRIVATE).getBoolean("usage_explained", false)) {
                    requestUsage()
                }
            }
            Step.USAGE -> {
                if (dialog?.isShowing == true) return
                ask(R.string.ui_usage_title, R.string.ui_usage_reason, R.string.ui_usage_open, {
                    finishUsagePrompt()
                    val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                    if (!openSettings(intent.setData(Uri.fromParts("package", packageName, null))) &&
                        !openSettings(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))) unavailable()
                }, ::finishUsagePrompt)
            }
        }
    }

    private fun requestUsage() {
        if (permissionStep != Step.NONE || hasUsageAccess()) return
        permissionStep = Step.USAGE
        root.post { if (!isDestroyed) proceed() }
    }

    private fun finishUsagePrompt() {
        getPreferences(MODE_PRIVATE).edit().putBoolean("usage_explained", true).apply()
        permissionStep = Step.NONE
    }

    private fun batterySettings() {
        val app = Uri.fromParts("package", packageName, null)
        // Some phones provide an app-specific power page. Always leave the choice to the user.
        if (!openSettings(Intent("android.settings.VIEW_ADVANCED_POWER_USAGE_DETAIL", app)) &&
            !openSettings(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) &&
            !openSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app))) unavailable()
    }

    private fun unavailable() {
        Toast.makeText(this, R.string.ui_settings_missing, Toast.LENGTH_LONG).show()
    }

    private fun openSettings(target: Intent) = try {
        startActivity(target)
        true
    } catch (_: android.content.ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    private fun requested() {
        permissionStep = Step.START
        proceed()
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code == 71 && permissionStep == Step.REQUEST) requested()
    }
}
