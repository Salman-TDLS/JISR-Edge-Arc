package com.jisrstudio.edgearc

import android.app.AlertDialog
import android.app.AppOpsManager
import android.app.Application
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 35], qualifiers = "w360dp-h800dp-mdpi")
class ProtectionTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val store get() = Store.get(app)

    private fun usage(allowed: Boolean) {
        val ops = requireNotNull(app.getSystemService(AppOpsManager::class.java))
        shadowOf(ops).setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName,
            if (allowed) AppOpsManager.MODE_ALLOWED else AppOpsManager.MODE_IGNORED)
        assertEquals(allowed, app.hasUsageAccess())
    }

    private fun View.descendants(): List<View> = if (this is ViewGroup)
        listOf(this) + (0 until childCount).flatMap { getChildAt(it).descendants() } else listOf(this)

    private fun View.tap(id: Int) {
        var target = descendants().filterIsInstance<TextView>().first { it.text == context.getString(id) } as View
        while (!target.isClickable) target = target.parent as View
        assertTrue(target.performClick())
    }

    @Test fun settingsPersistAndAccessIsOptional() {
        usage(false)
        store.update { it.copy(setup = true) }
        val activity = Robolectric.buildActivity(ArcActivity::class.java).setup()
        val root = activity.get().window.decorView
        root.tap(R.string.ui_restart)
        assertTrue(app.arcPreferences().getBoolean("startAfterRestart", false))
        root.tap(R.string.ui_bank)
        assertFalse(app.arcPreferences().getBoolean("hideBanking", true))
        root.tap(R.string.ui_bank)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(store.prefs.hideBanking)
        val dialog = requireNotNull(ShadowAlertDialog.getLatestAlertDialog())
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(shadowOf(app).nextStartedActivity)
        assertTrue(store.prefs.hideBanking)
        root.tap(R.string.ui_usage_grant)
        shadowOf(Looper.getMainLooper()).idle()
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(Settings.ACTION_USAGE_ACCESS_SETTINGS, shadowOf(app).nextStartedActivity.action)
        activity.pause().stop().destroy()
    }

    @Test fun privacyKeepsBankingAndPermissionControlsWithoutTheIlaPrompt() {
        usage(false)
        store.update { it.copy(setup = true) }
        val activity = Robolectric.buildActivity(ArcActivity::class.java).setup()
        val labels = activity.get().window.decorView.descendants()
            .filterIsInstance<TextView>().map { it.text.toString() }
        assertTrue(app.getString(R.string.ui_bank) in labels)
        assertTrue(app.getString(R.string.ui_usage_grant) in labels)
        assertTrue(app.getString(R.string.ui_overlay_review) in labels)
        assertFalse(app.getString(R.string.ui_ila_pin) in labels)
        assertFalse(app.getString(R.string.ui_ila_help) in labels)
        assertNull(shadowOf(app).nextStartedActivity)
        assertFalse(app.hasUsageAccess())
        assertFalse(store.prefs.enabled)
        activity.pause().stop().destroy()
    }

    @Test fun opensBatterySettingsWithoutRequestingExemption() {
        store.update { it.copy(setup = true) }
        val activity = Robolectric.buildActivity(ArcActivity::class.java).setup()
        activity.get().window.decorView.tap(R.string.ui_battery)
        val intent = shadowOf(app).nextStartedActivity
        assertTrue(intent.action in listOf("android.settings.VIEW_ADVANCED_POWER_USAGE_DETAIL",
            Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, Settings.ACTION_APPLICATION_DETAILS_SETTINGS))
        assertFalse(store.prefs.enabled)
        activity.pause().stop().destroy()
    }

    @Test fun overlayPermissionReviewStopsTheHandleAndReturningNeverRestartsIt() {
        usage(false)
        store.update { it.copy(setup = true) }
        val activity = Robolectric.buildActivity(ArcActivity::class.java).setup()
        store.update { it.copy(enabled = true) }
        activity.get().window.decorView.tap(R.string.ui_overlay_review)
        assertFalse(store.prefs.enabled)
        assertEquals(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, shadowOf(app).nextStartedActivity.action)
        activity.pause()
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
        activity.resume()
        assertFalse(store.prefs.enabled)
        assertNull(shadowOf(app).nextStartedService)
        activity.pause().stop().destroy()
    }

    @Test fun detectShortBankVisitsWithoutReplayingOldSessions() {
        usage(true)
        val manager = requireNotNull(app.getSystemService(UsageStatsManager::class.java))
        val events = shadowOf(manager)
        val time = System.currentTimeMillis()
        events.addEvent("other.launcher", time - 3000, UsageEvents.Event.ACTIVITY_RESUMED)
        events.addEvent("com.bankabc.ilabank", time - 1900, UsageEvents.Event.ACTIVITY_RESUMED)
        events.addEvent("other.launcher", time - 1000, UsageEvents.Event.ACTIVITY_STOPPED)
        fun checkAt(start: Long) = manager.resumeToCheck(time - 4000, time, start, emptyList())?.name
        assertEquals("com.bankabc.ilabank", checkAt(time))
        events.addEvent("other.launcher", time - 500, UsageEvents.Event.ACTIVITY_RESUMED)
        assertEquals("com.bankabc.ilabank", checkAt(time - 2500))
        assertEquals("other.launcher", checkAt(time))
        assertNull(manager.resumeToCheck(time - 100, time, time, emptyList()))
    }
}
