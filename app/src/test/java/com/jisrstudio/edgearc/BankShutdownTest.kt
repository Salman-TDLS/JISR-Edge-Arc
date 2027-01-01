package com.jisrstudio.edgearc

import android.app.AppOpsManager
import android.app.Application
import android.app.KeyguardManager
import android.app.Service
import android.app.usage.UsageEvents.Event.ACTIVITY_PAUSED
import android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED
import android.app.usage.UsageEvents.Event.ACTIVITY_STOPPED
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.graphics.drawable.ColorDrawable
import android.hardware.display.DisplayManager
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.view.Display
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings
import org.robolectric.shadows.ShadowUsageStatsManager.EventBuilder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 35])
class BankShutdownTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val stateStore get() = Store.get(app)
    private val mainQueue get() = shadowOf(Looper.getMainLooper())
    private val lock get() = shadowOf(requireNotNull(app.getSystemService(KeyguardManager::class.java)))
    private val ila = "com.bankabc.ilabank"
    private val photos = "org.example.photos"
    private val home = "com.sec.android.app.launcher"
    private val root = ArcService::class.java.getDeclaredField("root").apply { isAccessible = true }
    private val ArcService.view get() = this@BankShutdownTest.root.get(this) as ArcView?

    private fun event(pkg: String, type: Int = ACTIVITY_RESUMED) {
        mainQueue.idleFor(Duration.ofMillis(10)) // Keep successive lifecycle events distinct.
        val manager = requireNotNull(app.getSystemService(UsageStatsManager::class.java))
        shadowOf(manager).addEvent(EventBuilder.buildEvent().setPackage(pkg).setClass("$pkg.Main")
            .setInstanceId(pkg.hashCode() and Int.MAX_VALUE).setTimeStamp(System.currentTimeMillis())
            .setEventType(type).build())
    }

    // BankGuard polls on the main looper but queries UsageStats on a real worker.
    private fun await(message: String, condition: () -> Boolean) {
        repeat(400) {
            mainQueue.idleFor(Duration.ofMillis(25))
            if (condition()) return
            Thread.sleep(5)
        }
        fail(message)
    }

    private fun ArcService.awaitHandle() {
        await("Handle did not return") { view?.isShown == true && view?.isAttachedToWindow == true }
        assertTrue(ArcService.running && stateStore.prefs.enabled)
        assertFalse(shadowOf(this).isStoppedBySelf)
    }

    private fun ArcService.awaitBank() {
        await("The banking window was hidden but still attached") { view?.isAttachedToWindow != true }
        assertTrue(ArcService.running && stateStore.prefs.enabled)
        assertFalse(shadowOf(this).isForegroundStopped)
    }

    // Advance past the exit delay while giving the worker a chance to run each poll.
    private fun ArcService.staysDetached() {
        repeat(20) {
            mainQueue.idleFor(Duration.ofMillis(100))
            Thread.sleep(5)
            assertFalse(view?.isAttachedToWindow == true)
        }
        assertTrue(ArcService.running && stateStore.prefs.enabled)
    }

    private fun access(allowed: Boolean) {
        val ops = requireNotNull(app.getSystemService(AppOpsManager::class.java))
        shadowOf(ops).setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName,
            if (allowed) AppOpsManager.MODE_ALLOWED else AppOpsManager.MODE_IGNORED)
        assertEquals(allowed, app.hasUsageAccess())
    }

    @Suppress("DEPRECATION")
    private fun register(pkg: String, label: String): Entry {
        val resolve = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = pkg
                name = "$pkg.Main"
                exported = true
                enabled = true
                applicationInfo = ApplicationInfo().apply {
                    packageName = pkg
                    flags = ApplicationInfo.FLAG_INSTALLED
                    enabled = true
                }
            }
        }
        val pm = shadowOf(app.packageManager)
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.addResolveInfoForIntent(intent, resolve)
        pm.addResolveInfoForIntent(Intent(intent).setPackage(pkg), resolve)
        if (pkg == home) pm.addResolveInfoForIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), resolve)
        return Entry("$pkg/$pkg.Main", label, ColorDrawable())
    }

    private fun withHandle(usage: Boolean = true, test: ArcService.() -> Unit) {
        ShadowSettings.setCanDrawOverlays(true)
        Settings.Global.putInt(app.contentResolver, Settings.Global.BOOT_COUNT, 4)
        access(usage)
        shadowOf(requireNotNull(app.getSystemService(PowerManager::class.java))).setIsInteractive(true)
        lock.setKeyguardLocked(false)
        val display = requireNotNull(app.getSystemService(DisplayManager::class.java)).getDisplay(Display.DEFAULT_DISPLAY)
        shadowOf(requireNotNull(display)).setState(Display.STATE_ON)
        val apps = listOf(register(ila, "ila"), register(photos, "Photos"), register(home, "Home"))
        stateStore.update { it.copy(setup = true, enabled = true, hideBanking = true, startAfterRestart = true) }
        assertTrue(HandleRecovery.canResume(app, afterBoot = true))
        event(photos)

        val controller = Robolectric.buildService(ArcService::class.java).create()
        val service = controller.get()
        try {
            assertEquals(Service.START_STICKY, service.onStartCommand(Intent(app, ArcService::class.java), 0, 1))
            service.awaitHandle()
            stateStore.publishCatalog(listOf(stateStore.choices.first().copy(children = apps)))
            service.test()
        } finally {
            controller.destroy()
        }
    }

    private fun ArcService.assertStopped() {
        assertFalse(ArcService.running)
        assertTrue(shadowOf(this).isStoppedBySelf)
        assertTrue(shadowOf(this).isForegroundStopped)
        assertNull(view)
        assertFalse(stateStore.prefs.enabled)
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        app.sendBroadcast(Intent(Intent.ACTION_USER_PRESENT))
        mainQueue.idleFor(Duration.ofSeconds(2))
        assertNull(view)
        assertFalse(HandleRecovery.canResume(app))
        Settings.Global.putInt(app.contentResolver, Settings.Global.BOOT_COUNT, 5)
        assertFalse(HandleRecovery.canResume(app, afterBoot = true))
        BootReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test fun shortcutDetachesBeforeDispatchAndWaitsForIlaToStopBeforeReturningHome() = withHandle {
        val old = requireNotNull(view)
        val tap = Intent(app, IlaShortcutActivity::class.java).setAction(IlaShortcut.ACTION)
        val shortcut = Robolectric.buildActivity(IlaShortcutActivity::class.java, tap).create()
        assertFalse(old.isAttachedToWindow)
        assertEquals(ila, shadowOf(app).nextStartedActivity?.component?.packageName)
        assertTrue(shortcut.get().isFinishing)
        shortcut.destroy()
        // A delayed bank launch must not let a previous app restore the overlay.
        event(home)
        staysDetached()
        event(ila)
        event(ila, ACTIVITY_PAUSED)
        event(home)
        staysDetached()
        event(ila, ACTIVITY_STOPPED)
        awaitHandle()
        assertNull(shadowOf(app).nextStartedActivity)
    }

    @Test fun externalBankResumeRemovesWindowUntilOrdinaryAppReturns() = withHandle {
        val old = requireNotNull(view)
        event(ila)
        awaitBank()
        assertFalse(old.isAttachedToWindow)
        event(ila, ACTIVITY_STOPPED)
        event("com.android.systemui")
        staysDetached()
        event(photos)
        awaitHandle()
    }

    @Test fun switchingBanksAndUnlockingDoNotBringBackTheHandle() = withHandle {
        val other = "mobi.foo.benefit"
        event(ila)
        awaitBank()
        event(other)
        event(ila, ACTIVITY_STOPPED)
        staysDetached()
        lock.setKeyguardLocked(true)
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        mainQueue.idle()
        event(other, ACTIVITY_STOPPED)
        event("com.android.systemui")
        staysDetached()
        event(other)
        lock.setKeyguardLocked(false)
        app.sendBroadcast(Intent(Intent.ACTION_USER_PRESENT))
        staysDetached()
        event(other, ACTIVITY_STOPPED)
        event(photos)
        awaitHandle()
    }

    @Test fun repeatedBankVisitsRestoreAUsableHandleAndIgnoreOlderEvents() = withHandle {
        repeat(2) {
            assertTrue(ArcService.beginIlaLaunch(app))
            event(ila)
            awaitBank()
            event(photos)
            event(ila, ACTIVITY_STOPPED)
            awaitHandle()
            requireNotNull(view).performClick()
            mainQueue.idle()
            assertTrue(requireNotNull(view).isAttachedToWindow)
            requireNotNull(view).reset()
        }
    }

    @Test fun failedSecondTapPreservesTheFirstSession() = withHandle {
        event(ila)
        awaitBank()
        assertTrue(ArcService.beginIlaLaunch(app))
        ArcService.cancelIlaLaunch()
        staysDetached()
        event(ila, ACTIVITY_STOPPED)
        event(home)
        awaitHandle()
    }

    @Test fun cancelledShortcutRestoresTheHandle() = withHandle {
        assertTrue(ArcService.beginIlaLaunch(app))
        assertFalse(view?.isAttachedToWindow == true)
        ArcService.cancelIlaLaunch()
        awaitHandle()
    }

    @Test fun turningOffTheTileDuringBankingCancelsAutomaticReturn() = withHandle {
        event(ila)
        awaitBank()
        event(ila, ACTIVITY_STOPPED)
        event(photos)
        ArcService.stop(app)
        assertStopped()
    }

    @Test fun losingUsageAccessDuringBankingStopsTheHandle() = withHandle {
        event(ila)
        awaitBank()
        access(false)
        app.sendBroadcast(Intent(Intent.ACTION_USER_PRESENT))
        await("Handle kept watching after Usage Access was removed") { !ArcService.running }
        assertStopped()
    }

    @Test fun tileStopsHandleBeforeOpeningBankWithoutUsageAccess() = withHandle(usage = false) {
        val old = requireNotNull(view)
        ArcService.stop(app)
        assertFalse(old.isAttachedToWindow)
        assertStopped()
    }

    @Test fun shortcutWithoutUsageAccessStopsBeforeBankingAndCannotAutoResume() = withHandle(usage = false) {
        val old = requireNotNull(view)
        assertTrue(ArcService.beginIlaLaunch(app))
        assertFalse(old.isAttachedToWindow)
        assertStopped()
    }

    @Test fun directBankLaunchDetachesBeforeDispatchWithoutUsageAccess() = withHandle(usage = false) {
        val old = requireNotNull(view)
        launch(stateStore.entry("$ila/$ila.Main"))
        assertNull(shadowOf(app).nextStartedActivity)
        mainQueue.idle()
        assertFalse(old.isAttachedToWindow)
        assertEquals(ila, shadowOf(app).nextStartedActivity?.component?.packageName)
        assertStopped()
    }

    @Test fun missingBankAppLeavesTheOverlayOff() = withHandle(usage = false) {
        launch(Entry("$ila/missing", "ila", ColorDrawable()))
        mainQueue.idle()
        assertNull(shadowOf(app).nextStartedActivity)
        assertStopped()
    }
}
