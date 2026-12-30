package com.jisrstudio.edgearc

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings

/** Runs after first unlock. Avoid loading the app catalog on phones that opted out. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (HandleRecovery.canResume(context, afterBoot = true)) ArcService.start(context)
    }
}

internal object HandleRecovery {
    fun bootCount(context: Context): Int =
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)

    /** A sticky service can recover during its original boot without opting into future boots. */
    fun canResume(context: Context, afterBoot: Boolean = false): Boolean {
        val saved = context.arcPreferences().all
        if (saved["setup"] != true || saved["enabled"] != true) return false
        if (saved["startAfterRestart"] != true) {
            if (afterBoot) return false
            val boot = bootCount(context)
            if (boot < 0 || saved["enabledBoot"] != boot) return false
        }
        if (!Settings.canDrawOverlays(context)) return false
        val enabledAt = saved["enabledAt"] as? Long ?: return false
        // Android's Task Manager can stop the app without calling onDestroy. An older
        // Stop must not override a new manual activation, even across process deaths.
        val manager = context.getSystemService(ActivityManager::class.java) ?: return false
        return try {
            manager.getHistoricalProcessExitReasons(context.packageName, 0, 0).none {
                it.timestamp >= enabledAt && it.reason == ApplicationExitInfo.REASON_USER_REQUESTED
            }
        } catch (_: RuntimeException) {
            false
        }
    }
}
