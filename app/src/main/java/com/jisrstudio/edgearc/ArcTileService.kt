package com.jisrstudio.edgearc

import android.app.PendingIntent
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.drawable.Icon
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** SystemUI binds this tile while the shade is open. Merely viewing it never starts the handle. */
class ArcTileService : TileService() {
    // Read the Store's preferences directly so opening the shade while Edge Arc
    // is off won't load the whole app catalog.
    private val saved by lazy { arcPreferences() }
    private var listening = false
    private val changes = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == "enabled" || key == "setup") {
            // Let the settings click finish requesting a foreground start first.
            mainExecutor.execute { render() }
        }
    }

    override fun onTileAdded() {
        TilePlacement.record(this, true)
    }

    override fun onTileRemoved() {
        stopObserving()
        TilePlacement.record(this, false)
    }

    override fun onStartListening() {
        if (qsTile == null) return
        TilePlacement.record(this, true)
        listening = true
        saved.registerOnSharedPreferenceChangeListener(changes)
        render()
    }

    override fun onStopListening() = stopObserving()

    override fun onDestroy() {
        stopObserving()
        super.onDestroy()
    }

    private fun stopObserving() {
        if (!listening) return
        listening = false
        saved.unregisterOnSharedPreferenceChangeListener(changes)
    }

    // A Task Manager stop can leave the previous enabled preference on disk.
    private fun active() = (ArcService.running || ArcService.starting) &&
        saved.getBoolean("enabled", false) && Settings.canDrawOverlays(this)

    private fun render() {
        if (!listening) return
        qsTile?.apply {
            label = getString(R.string.tile_label)
            contentDescription = label
            icon = Icon.createWithResource(this@ArcTileService, R.drawable.ic_tile)
            state = if (active()) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        if (isLocked) unlockAndRun { toggle() } else toggle()
    }

    private fun toggle() {
        if (active()) {
            ArcService.stop(this)
        } else if (!saved.getBoolean("setup", false) || !Settings.canDrawOverlays(this)) {
            openSettings()
        } else {
            val store = Store.get(this)
            // Reset a stale activation timestamp only on an explicit tap. A
            // recoverable same-boot banking pause must survive a process death.
            if (store.prefs.enabled && !HandleRecovery.canResume(this)) {
                store.update { it.copy(enabled = false) }
            }
            store.update { it.copy(enabled = true) }
            ArcService.start(this)
            if (!store.prefs.enabled) openSettings()
        }
        render()
    }

    @Suppress("DEPRECATION")
    private fun openSettings() {
        val intent = Intent(this, ArcActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 2, intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            startActivityAndCollapse(intent)
        }
    }
}
