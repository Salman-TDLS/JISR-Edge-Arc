package com.jisrstudio.edgearc

import android.Manifest
import android.app.AlertDialog
import android.app.AppOpsManager
import android.app.Application
import android.content.pm.PackageManager
import android.os.Looper
import android.os.Process
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowSettings

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 35], qualifiers = "w360dp-h800dp-mdpi")
class PermissionDialogTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val store get() = Store.get(app)

    private fun View.enableLabel(): View? {
        if (this is TextView && text == context.getString(R.string.ui_enable)) return this
        if (this is ViewGroup) {
            for (index in 0 until childCount) getChildAt(index).enableLabel()?.let { return it }
        }
        return null
    }

    private fun ArcActivity.toggle() {
        var target = requireNotNull(window.decorView.enableLabel())
        while (!target.isClickable) target = target.parent as View
        assertTrue(target.performClick())
        shadowOf(Looper.getMainLooper()).idle()
    }

    @After fun cleanupPendingStart() {
        // Robolectric records startForegroundService without instantiating the service.
        if (ArcService.starting) Robolectric.buildService(ArcService::class.java).create().destroy()
    }

    @Test fun overlayExplanationHasThemedButtonsAndCanBeDeferred() {
        ShadowSettings.setCanDrawOverlays(false)
        val activity = Robolectric.buildActivity(ArcActivity::class.java).setup()
        activity.get().toggle()
        val dialog = requireNotNull(ShadowAlertDialog.getLatestAlertDialog())
        assertEquals(Ui.card, dialog.getButton(AlertDialog.BUTTON_POSITIVE).currentTextColor)
        assertEquals(Ui.teal, dialog.getButton(AlertDialog.BUTTON_NEGATIVE).currentTextColor)
        dialog.cancel()
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(store.prefs.enabled)
        assertNull(shadowOf(activity.get()).lastRequestedPermission)
        activity.pause().stop().destroy()
    }

    @Test @Config(sdk = [35])
    fun denialStillEnablesAndUsageWaitsUntilSystemPromptReturns() {
        ShadowSettings.setCanDrawOverlays(true)
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val ops = requireNotNull(app.getSystemService(AppOpsManager::class.java))
        shadowOf(ops).setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName,
            AppOpsManager.MODE_IGNORED)
        val activity = Robolectric.buildActivity(ArcActivity::class.java).setup()
        activity.get().toggle()
        val request = requireNotNull(shadowOf(activity.get()).lastRequestedPermission)
        assertArrayEquals(arrayOf(Manifest.permission.POST_NOTIFICATIONS), request.requestedPermissions)
        assertFalse(ShadowAlertDialog.getLatestAlertDialog()?.isShowing == true)
        activity.pause()
        activity.get().onRequestPermissionsResult(request.requestCode, request.requestedPermissions,
            intArrayOf(PackageManager.PERMISSION_DENIED))
        assertFalse(store.prefs.enabled)
        activity.resume()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(store.prefs.enabled)
        val usage = requireNotNull(ShadowAlertDialog.getLatestAlertDialog())
        assertEquals(app.getString(R.string.ui_usage_open), usage.getButton(AlertDialog.BUTTON_POSITIVE).text)
        usage.cancel()
        shadowOf(Looper.getMainLooper()).idle()
        activity.get().toggle()
        assertFalse(store.prefs.enabled)
        activity.get().toggle()
        assertTrue(store.prefs.enabled)
        assertSame(request, shadowOf(activity.get()).lastRequestedPermission)
        assertFalse(usage.isShowing)
        activity.pause().stop().destroy()
    }

    @Test @Config(sdk = [31])
    fun android12EnablesWithoutNotificationPrompt() {
        ShadowSettings.setCanDrawOverlays(true)
        store.update { it.copy(setup = true, hideBanking = false) }
        val activity = Robolectric.buildActivity(ArcActivity::class.java).setup()
        activity.get().toggle()
        assertTrue(store.prefs.enabled)
        assertNull(shadowOf(activity.get()).lastRequestedPermission)
        assertFalse(ShadowAlertDialog.getLatestAlertDialog()?.isShowing == true)
        activity.pause().stop().destroy()
    }
}
