package com.jisrstudio.edgearc

import android.app.Activity
import android.app.NotificationManager
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.graphics.drawable.Icon
import android.os.Build
import android.view.View
import android.widget.LinearLayout

/** Placement and activation are independent. Removing a tile never disables the handle. */
internal object TilePlacement {
    private const val KEY = "quickSettingsTile"

    fun record(context: Context, added: Boolean) {
        val prefs = context.arcPreferences()
        if (prefs.getBoolean(KEY, false) != added) prefs.edit().putBoolean(KEY, added).apply()
    }

    fun request(activity: Activity, manual: () -> Unit) {
        if (Build.VERSION.SDK_INT < 33) return manual()
        val context = activity.applicationContext
        try {
            val bar = activity.getSystemService(StatusBarManager::class.java) ?: return manual()
            bar.requestAddTileService(ComponentName(activity, ArcTileService::class.java),
                activity.getString(R.string.tile_label), Icon.createWithResource(activity, R.drawable.ic_tile),
                activity.mainExecutor) { result ->
                when (result) {
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED,
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> record(context, true)
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED,
                    StatusBarManager.TILE_ADD_REQUEST_ERROR_REQUEST_IN_PROGRESS -> Unit
                    else -> manual()
                }
            }
        } catch (_: RuntimeException) {
            // Some manufacturers only support placement in the panel editor.
            manual()
        }
    }

    /** Hide the one-time shortcut when added, even if the system dialog never paused this activity. */
    fun watch(button: View) {
        val prefs = button.context.arcPreferences()
        fun refresh() {
            button.visibility = if (prefs.getBoolean(KEY, false)) View.GONE else View.VISIBLE
        }
        button.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener,
            SharedPreferences.OnSharedPreferenceChangeListener {
            override fun onViewAttachedToWindow(view: View) {
                prefs.registerOnSharedPreferenceChangeListener(this)
                refresh()
            }
            override fun onViewDetachedFromWindow(view: View) {
                prefs.unregisterOnSharedPreferenceChangeListener(this)
            }
            override fun onSharedPreferenceChanged(prefs: SharedPreferences, key: String?) {
                if (key == KEY || key == null) refresh()
            }
        })
        refresh()
    }
}

/** Show the system shortcut only on phones that can still display the service notice. */
internal class HandleNoticeSettings(context: Context, click: () -> Unit) : LinearLayout(context) {
    init {
        orientation = VERTICAL
        divider()
        addView(context.button(R.string.tile_hide_notice, click = click), Ui.match, Ui.wrap)
        refresh()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) refresh()
    }

    private fun refresh() {
        val manager = context.getSystemService(NotificationManager::class.java)
        visibility = if (manager?.areNotificationsEnabled() == true &&
            manager.getNotificationChannel(ArcService.CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
        ) VISIBLE else GONE
    }
}
