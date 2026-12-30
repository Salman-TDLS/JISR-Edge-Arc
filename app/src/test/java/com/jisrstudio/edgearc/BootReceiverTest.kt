package com.jisrstudio.edgearc

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Intent
import android.provider.Settings
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivityManager.ApplicationExitInfoBuilder
import org.robolectric.shadows.ShadowSettings

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 35])
class BootReceiverTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val store get() = Store.get(app)

    @Before fun prepare() {
        ShadowSettings.setCanDrawOverlays(true)
        Settings.Global.putInt(app.contentResolver, Settings.Global.BOOT_COUNT, 4)
    }

    private fun reboot() {
        Settings.Global.putInt(app.contentResolver, Settings.Global.BOOT_COUNT, 5)
        BootReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
    }

    @Test fun stickyRecoveryDoesNotGrantPermissionToStartOnBoot() {
        assertTrue(store.prefs.hideBanking)
        assertFalse(store.prefs.startAfterRestart)
        store.update { it.copy(setup = true, enabled = true) }
        assertTrue(HandleRecovery.canResume(app))
        reboot()
        assertNull(shadowOf(app).nextStartedService)
        assertFalse(HandleRecovery.canResume(app))
    }

    @Test fun bootStartsTheForegroundServiceOnceAfterOptIn() {
        store.update { it.copy(setup = true, enabled = true, startAfterRestart = true) }
        BootReceiver().onReceive(app, Intent(Intent.ACTION_LOCKED_BOOT_COMPLETED))
        assertNull(shadowOf(app).nextStartedService)
        reboot()
        reboot()
        assertEquals(ArcService::class.java.name, shadowOf(app).nextStartedService?.component?.className)
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test fun disabledOrRevokedOverlayStaysOff() {
        store.update { it.copy(setup = true, enabled = true, startAfterRestart = true) }
        ShadowSettings.setCanDrawOverlays(false)
        reboot()
        assertFalse(HandleRecovery.canResume(app))
        assertNull(shadowOf(app).nextStartedService)
        store.update { it.copy(enabled = false) }
        ShadowSettings.setCanDrawOverlays(true)
        reboot()
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test fun onlyUserStopsSinceLastEnableBlockRecovery() {
        store.update { it.copy(setup = true, enabled = true, startAfterRestart = true) }
        val enabledAt = app.arcPreferences().getLong("enabledAt", -1)
        val manager = shadowOf(requireNotNull(app.getSystemService(ActivityManager::class.java)))
        fun exit(reason: Int, timestamp: Long) {
            manager.addApplicationExitInfo(ApplicationExitInfoBuilder.newBuilder()
                .setProcessName(app.packageName).setReason(reason).setTimestamp(timestamp).build())
        }
        exit(ApplicationExitInfo.REASON_USER_REQUESTED, enabledAt - 1)
        exit(ApplicationExitInfo.REASON_LOW_MEMORY, enabledAt + 1)
        exit(ApplicationExitInfo.REASON_USER_STOPPED, enabledAt + 1) // A user profile stopped.
        assertTrue(HandleRecovery.canResume(app))
        exit(ApplicationExitInfo.REASON_USER_REQUESTED, enabledAt + 2)
        assertFalse(HandleRecovery.canResume(app))
        reboot()
        assertNull(shadowOf(app).nextStartedService)
    }
}
