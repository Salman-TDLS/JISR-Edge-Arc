package com.jisrstudio.edgearc

import android.app.Activity
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Bundle
import android.widget.Toast

internal object IlaShortcut {
    private const val ID = "ila-via-arc"
    const val PACKAGE_NAME = "com.bankabc.ilabank"
    const val ACTION = "com.jisrstudio.edgearc.OPEN_ILA"

    // Resolve on every tap. App updates can replace a launcher activity, and
    // no package name, URL, credentials or destination come from the shortcut.
    private fun destination(context: Context): Intent? = try {
        context.launchableActivities(PACKAGE_NAME).firstOrNull {
            it.activityInfo.packageName == PACKAGE_NAME && !it.activityInfo.name.isNullOrBlank()
        }?.let {
            Intent.makeMainActivity(ComponentName(PACKAGE_NAME, it.activityInfo.name))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
    } catch (_: RuntimeException) {
        null
    }

    fun pin(activity: Activity) {
        if (destination(activity) == null) return activity.notice(R.string.ila_missing)
        try {
            val manager = activity.getSystemService(ShortcutManager::class.java)
            if (manager == null || !manager.isRequestPinShortcutSupported) {
                return activity.notice(R.string.ila_pin_unavailable)
            }
            if (manager.pinnedShortcuts.any { it.id == ID && it.isEnabled }) {
                return activity.notice(R.string.ila_already_pinned)
            }
            val shortcut = ShortcutInfo.Builder(activity, ID)
                .setShortLabel(activity.getString(R.string.ila_short_label))
                .setIcon(Icon.createWithResource(activity, R.drawable.ic_ila_shortcut))
                .setIntent(Intent(activity, IlaShortcutActivity::class.java).setAction(ACTION))
                .build()
            // Android asks for confirmation. A true return only means the request was sent.
            if (!manager.requestPinShortcut(shortcut, null)) activity.notice(R.string.ila_pin_unavailable)
        } catch (_: RuntimeException) {
            activity.notice(R.string.ila_pin_unavailable)
        }
    }

    fun launch(activity: Activity) {
        val target = destination(activity) ?: return activity.notice(R.string.ila_missing)
        if (!ArcService.beginIlaLaunch(activity)) return activity.notice(R.string.ila_pause_failed)
        try {
            activity.startActivity(target)
        } catch (_: RuntimeException) {
            ArcService.cancelIlaLaunch()
            activity.notice(R.string.ila_launch_failed)
        }
    }

    private fun Context.notice(message: Int) =
        Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
}

/** A private, one-shot handoff. All banking UI belongs to the installed app. */
class IlaShortcutActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        try {
            if (state != null || intent.action != IlaShortcut.ACTION ||
                intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0 ||
                getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != false) return
            IlaShortcut.launch(this)
        } finally {
            finish()
        }
    }
}
