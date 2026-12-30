package com.jisrstudio.edgearc

import android.app.Application
import android.app.NotificationManager
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Looper
import android.provider.Settings
import android.service.quicksettings.TileService
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import java.util.concurrent.Executor
import java.util.function.Consumer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 35])
class TilePlacementTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()

    private fun View.walk(): List<View> = if (this is ViewGroup)
        listOf(this) + (0 until childCount).flatMap { getChildAt(it).walk() } else listOf(this)

    private fun View.button(id: Int) =
        walk().filterIsInstance<TextView>().first { it.text == context.getString(id) }

    @Test fun systemCanBindTheToggleAndResolveLongPress() {
        val pm = app.packageManager
        val info = pm.getServiceInfo(ComponentName(app, ArcTileService::class.java), PackageManager.GET_META_DATA)
        assertTrue(info.exported)
        assertEquals("android.permission.BIND_QUICK_SETTINGS_TILE", info.permission)
        assertTrue(info.metaData.getBoolean("android.service.quicksettings.TOGGLEABLE_TILE"))
        assertEquals(R.drawable.ic_tile, info.icon)
        val intent = Intent(TileService.ACTION_QS_TILE_PREFERENCES).setPackage(app.packageName)
        assertEquals(ArcActivity::class.java.name, intent.resolveActivity(pm)?.className)
    }

    @Test fun noticeShortcutOnlyAppearsIfNotificationsAreAllowed() {
        Store.get(app).update { it.copy(setup = true) }
        val manager = requireNotNull(app.getSystemService(NotificationManager::class.java))
        shadowOf(manager).setNotificationsEnabled(true)
        val activity = Robolectric.buildActivity(ArcActivity::class.java).setup()
        val button = activity.get().window.decorView.button(R.string.tile_hide_notice)
        val controls = button.parent as View
        assertEquals(View.VISIBLE, controls.visibility)
        button.performClick()
        val settings = shadowOf(app).nextStartedActivity
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, settings.action)
        assertEquals(app.packageName, settings.getStringExtra(Settings.EXTRA_APP_PACKAGE))
        shadowOf(manager).setNotificationsEnabled(false)
        controls.onWindowFocusChanged(true)
        assertEquals(View.GONE, controls.visibility)
        activity.pause().stop().destroy()
    }

    @Test @Config(sdk = [31])
    fun android12ShowsManualStepsOnlyOnDemand() {
        Store.get(app).update { it.copy(setup = true) }
        val activity = Robolectric.buildActivity(ArcActivity::class.java).setup()
        val button = activity.get().window.decorView.button(R.string.tile_add)
        assertFalse(ShadowAlertDialog.getLatestAlertDialog()?.isShowing == true)
        button.performClick()
        assertTrue(ShadowAlertDialog.getLatestAlertDialog().isShowing)
        assertFalse(Store.get(app).prefs.enabled)
        activity.pause().stop().destroy()
    }

    // Simulate the system placement dialog. Robolectric has no Quick Settings panel.
    @Implements(StatusBarManager::class, minSdk = 33)
    class PlacementDialog {
        companion object {
            var choice = StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED
            var requests = 0
        }
        @Implementation
        protected fun requestAddTileService(component: ComponentName, label: CharSequence,
            icon: Icon, executor: Executor, callback: Consumer<Int>) {
            assertEquals(ArcTileService::class.java.name, component.className)
            assertEquals("Edge Arc", label.toString())
            assertEquals(R.drawable.ic_tile, icon.resId)
            requests++
            executor.execute { callback.accept(choice) }
        }
    }

    @Test @Config(sdk = [35], shadows = [PlacementDialog::class])
    fun addingIsExplicitAndRemovalRestoresTheButton() {
        PlacementDialog.requests = 0
        Store.get(app).update { it.copy(setup = true) }
        val activity = Robolectric.buildActivity(ArcActivity::class.java).setup()
        val button = activity.get().window.decorView.button(R.string.tile_add)
        val section = button.parent as View
        assertEquals(0, PlacementDialog.requests)
        for (result in listOf(StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED,
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED,
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED)) {
            assertEquals(View.VISIBLE, section.visibility)
            PlacementDialog.choice = result
            button.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            val declined = result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED
            assertEquals(if (declined) View.VISIBLE else View.GONE, section.visibility)
            assertFalse(Store.get(app).prefs.enabled)
            assertNull(shadowOf(activity.get()).lastRequestedPermission)
            if (!declined) TilePlacement.record(app, false)
        }
        assertEquals(3, PlacementDialog.requests)
        assertEquals(View.VISIBLE, section.visibility)
        activity.pause().stop().destroy()
    }
}
