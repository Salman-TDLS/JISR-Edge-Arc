package com.jisrstudio.edgearc

import android.app.AppOpsManager
import android.app.Application
import android.app.KeyguardManager
import android.app.Service
import android.app.usage.UsageEvents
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 35])
class BankShutdownTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val store get() = Store.get(app)
    private val main get() = shadowOf(Looper.getMainLooper())

    private fun resume(packageName: String) {
        val manager = requireNotNull(app.getSystemService(UsageStatsManager::class.java))
        shadowOf(manager).addEvent(packageName, System.currentTimeMillis(), UsageEvents.Event.ACTIVITY_RESUMED)
    }

    // BankGuard polls on the main looper but queries UsageStats on a real worker.
    private fun await(message: String, condition: () -> Boolean) {
        repeat(400) {
            main.idleFor(Duration.ofMillis(25))
            if (condition()) return
            Thread.sleep(5)
        }
        fail(message)
    }

    private fun withHandle(usage: Boolean, stop: (ArcService) -> Unit) {
        ShadowSettings.setCanDrawOverlays(true)
        Settings.Global.putInt(app.contentResolver, Settings.Global.BOOT_COUNT, 4)
        val ops = requireNotNull(app.getSystemService(AppOpsManager::class.java))
        shadowOf(ops).setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName,
            if (usage) AppOpsManager.MODE_ALLOWED else AppOpsManager.MODE_IGNORED)
        assertEquals(usage, app.hasUsageAccess())
        shadowOf(requireNotNull(app.getSystemService(PowerManager::class.java))).setIsInteractive(true)
        shadowOf(requireNotNull(app.getSystemService(KeyguardManager::class.java))).setKeyguardLocked(false)
        val display = requireNotNull(app.getSystemService(DisplayManager::class.java)).getDisplay(Display.DEFAULT_DISPLAY)
        shadowOf(requireNotNull(display)).setState(Display.STATE_ON)
        store.update { it.copy(setup = true, enabled = true, hideBanking = true, startAfterRestart = true) }
        assertTrue(HandleRecovery.canResume(app, afterBoot = true))
        resume("org.example.photos")

        val controller = Robolectric.buildService(ArcService::class.java).create()
        val service = controller.get()
        try {
            assertEquals(Service.START_STICKY, service.onStartCommand(Intent(app, ArcService::class.java), 0, 1))
            val root = ArcService::class.java.getDeclaredField("root").apply { isAccessible = true }
            val view = root.get(service) as ArcView
            await("Handle never appeared over the ordinary app") { view.isAttachedToWindow && view.isShown }
            assertTrue(ArcService.running && store.prefs.enabled)
            assertFalse(shadowOf(service).isStoppedBySelf)

            stop(service)
            assertFalse(ArcService.running)
            assertTrue(shadowOf(service).isStoppedBySelf)
            assertTrue(shadowOf(service).isForegroundStopped)
            assertNull(root.get(service))
            assertFalse(view.isAttachedToWindow)
            assertFalse(store.prefs.enabled)
            app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
            app.sendBroadcast(Intent(Intent.ACTION_USER_PRESENT))
            main.idleFor(Duration.ofSeconds(1))
            assertFalse(view.isAttachedToWindow)
            assertFalse(HandleRecovery.canResume(app))
        } finally {
            controller.destroy()
        }

        Settings.Global.putInt(app.contentResolver, Settings.Global.BOOT_COUNT, 5)
        assertFalse(HandleRecovery.canResume(app, afterBoot = true))
        BootReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test fun externalBankResumeStopsServiceAndPreventsRecovery() {
        withHandle(usage = true) {
            resume("com.bankabc.ilabank")
            await("Bank resumed but the service kept running") { !ArcService.running }
        }
    }

    @Test fun tileStopsHandleBeforeOpeningBankWithoutUsageAccess() {
        withHandle(usage = false) {
            ArcService.stop(app)
        }
    }

    @Suppress("DEPRECATION")
    @Test fun directBankLaunchDetachesBeforeDispatchWithoutUsageAccess() {
        val bank = "com.bankabc.ilabank"
        val activity = "$bank.Main"
        val resolve = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = bank
                name = activity
                exported = true
                enabled = true
                applicationInfo = ApplicationInfo().apply {
                    packageName = bank
                    flags = ApplicationInfo.FLAG_INSTALLED
                    enabled = true
                }
            }
        }
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        shadowOf(app.packageManager).addResolveInfoForIntent(intent.setPackage(bank), resolve)
        withHandle(usage = false) { service ->
            val entry = Entry("$bank/$activity", "ila", ColorDrawable())
            store.publishCatalog(listOf(store.choices.first().copy(children = listOf(entry))))
            service.launch(entry)
            assertNull(shadowOf(app).nextStartedActivity)
            main.idle()
            assertFalse(ArcService.running)
            assertEquals(bank, shadowOf(app).nextStartedActivity?.component?.packageName)
        }
    }

    @Test fun missingBankAppLeavesTheOverlayOff() {
        withHandle(usage = false) { service ->
            service.launch(Entry("com.bankabc.ilabank/missing", "ila", ColorDrawable()))
            main.idle()
            assertNull(shadowOf(app).nextStartedActivity)
        }
    }
}
