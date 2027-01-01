package com.jisrstudio.edgearc

import android.app.Activity
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.content.pm.ShortcutManager
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowShortcutManager
import org.robolectric.shadows.ShadowToast

@Suppress("DEPRECATION")
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 35])
class IlaShortcutTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val manager get() = requireNotNull(app.getSystemService(ShortcutManager::class.java))
    private val destination = ComponentName("com.bankabc.ilabank", "com.bankabc.ilabank.Main")

    private fun installBank() {
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setPackage(destination.packageName)
        shadowOf(app.packageManager).addResolveInfoForIntent(query, ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = destination.packageName
                name = destination.className
                exported = true
                enabled = true
                applicationInfo = ApplicationInfo().apply {
                    packageName = destination.packageName
                    enabled = true
                    flags = ApplicationInfo.FLAG_INSTALLED
                }
            }
        })
    }

    private fun pin() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        IlaShortcut.pin(controller.get())
        controller.pause().stop().destroy()
    }

    private fun tap(intent: Intent) {
        val controller = Robolectric.buildActivity(IlaShortcutActivity::class.java, intent).create()
        assertTrue(controller.get().isFinishing)
        controller.destroy()
    }

    @Test fun pinUsesPrivateHandoffAndOnlyLaunchesIlaWithoutEnablingTheHandle() {
        installBank()
        shadowOf(manager).setIsRequestPinShortcutSupported(true)
        shadowOf(requireNotNull(app.getSystemService(KeyguardManager::class.java))).setKeyguardLocked(false)
        pin()
        val shortcut = manager.pinnedShortcuts.single()
        assertEquals(app.getString(R.string.ila_short_label), shortcut.shortLabel)
        val intent = requireNotNull(shortcut.intent)
        val handoff = ComponentName(app, IlaShortcutActivity::class.java)
        assertEquals(handoff, intent.component)
        assertFalse(app.packageManager.getActivityInfo(handoff, 0).exported)
        assertNull(shadowOf(app).nextStartedActivity)
        tap(intent.putExtra("package", "org.other").putExtra("url", "https://example.org"))
        val launched = requireNotNull(shadowOf(app).nextStartedActivity)
        assertEquals(Intent.ACTION_MAIN, launched.action)
        assertTrue(launched.hasCategory(Intent.CATEGORY_LAUNCHER))
        assertEquals(destination, launched.component)
        assertNull(launched.data)
        assertFalse(launched.hasExtra("package") || launched.hasExtra("url"))
        assertFalse(Store.get(app).prefs.enabled)
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test fun pinDetectsDuplicatesAndCanBeAddedAfterRemoval() {
        installBank()
        shadowOf(manager).setIsRequestPinShortcutSupported(true)
        pin()
        val id = manager.pinnedShortcuts.single().id
        pin()
        assertEquals(app.getString(R.string.ila_already_pinned), ShadowToast.getTextOfLatestToast())
        assertEquals(1, manager.pinnedShortcuts.size)
        ShadowShortcutManager.reset()
        shadowOf(manager).setIsRequestPinShortcutSupported(true)
        pin()
        assertEquals(id, manager.pinnedShortcuts.single().id)
    }

    @Test fun missingBankAndUnsupportedLauncherDoNotPinOrLaunch() {
        shadowOf(manager).setIsRequestPinShortcutSupported(true)
        pin()
        assertEquals(app.getString(R.string.ila_missing), ShadowToast.getTextOfLatestToast())
        assertTrue(manager.pinnedShortcuts.isEmpty())
        tap(Intent(app, IlaShortcutActivity::class.java).setAction(IlaShortcut.ACTION))
        assertNull(shadowOf(app).nextStartedActivity)
        installBank()
        shadowOf(manager).setIsRequestPinShortcutSupported(false)
        pin()
        assertEquals(app.getString(R.string.ila_pin_unavailable), ShadowToast.getTextOfLatestToast())
        assertTrue(manager.pinnedShortcuts.isEmpty())
    }

    @Test fun invalidAndLockedRequestsNeverStartABank() {
        installBank()
        val lock = shadowOf(requireNotNull(app.getSystemService(KeyguardManager::class.java)))
        lock.setKeyguardLocked(false)
        tap(Intent(app, IlaShortcutActivity::class.java).setAction(Intent.ACTION_VIEW))
        tap(Intent(app, IlaShortcutActivity::class.java).setAction(IlaShortcut.ACTION)
            .addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY))
        lock.setKeyguardLocked(true)
        tap(Intent(app, IlaShortcutActivity::class.java).setAction(IlaShortcut.ACTION))
        assertNull(shadowOf(app).nextStartedActivity)
    }
}
