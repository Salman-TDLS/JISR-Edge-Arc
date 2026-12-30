package com.jisrstudio.edgearc

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.os.Looper
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowSettings
import org.robolectric.shadows.ShadowTileService

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 35])
class ArcTileServiceTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val store get() = Store.get(app)
    private val service by lazy { Robolectric.buildService(ArcTileService::class.java).create().get() }
    private val tile get() = requireNotNull(service.qsTile)

    @Before fun prepare() {
        finishPendingStart()
        ShadowSettings.setCanDrawOverlays(true)
        Settings.Global.putInt(app.contentResolver, Settings.Global.BOOT_COUNT, 4)
    }

    @After fun cleanUp() {
        // Robolectric 4.16's ShadowTileService isn't a ShadowService, so the
        // generic service teardown can't dispatch TileService.onDestroy().
        service.onStopListening()
        finishPendingStart()
    }

    private fun finishPendingStart() {
        // A recorded startForegroundService doesn't create ArcService. Complete
        // its lifecycle so the static start guard never leaks across tests.
        if (ArcService.starting) Robolectric.buildService(ArcService::class.java).create().destroy()
    }

    @Test fun onlyAnUnlockedTapCanToggleTheHandle() {
        store.update { it.copy(setup = true, left = true, startAfterRestart = true) }
        service.onTileAdded()
        service.onStartListening()
        assertEquals(app.getString(R.string.tile_label), tile.label)
        assertEquals(Tile.STATE_INACTIVE, tile.state)
        assertNull(shadowOf(app).nextStartedService)
        shadowOf(service).setLocked(true)
        service.onClick()
        assertFalse(service.isLocked)
        assertTrue(store.prefs.enabled)
        assertEquals(Tile.STATE_ACTIVE, tile.state)
        assertEquals(ArcService::class.java.name, shadowOf(app).nextStartedService?.component?.className)
        service.onClick()
        assertFalse(store.prefs.enabled)
        assertEquals(Tile.STATE_INACTIVE, tile.state)
        assertFalse(HandleRecovery.canResume(app, afterBoot = true))
        assertTrue(store.prefs.left && store.prefs.startAfterRestart)
    }

    @Test fun externalChangesRefreshOnlyWhileListeningAndRemovalDoesNotStopTheHandle() {
        store.update { it.copy(setup = true) }
        service.onStartListening()
        store.update { it.copy(enabled = true) }
        ArcService.start(app)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(Tile.STATE_ACTIVE, tile.state)
        service.onStopListening()
        ArcService.stop(app)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(Tile.STATE_ACTIVE, tile.state)
        service.onStartListening()
        assertEquals(Tile.STATE_INACTIVE, tile.state)
        service.onClick()
        service.onTileRemoved()
        assertTrue(store.prefs.enabled)
    }

    @Test fun staleEnabledFlagAfterRestartNeedsOneTapToActivate() {
        store.update { it.copy(setup = true, enabled = true) }
        Settings.Global.putInt(app.contentResolver, Settings.Global.BOOT_COUNT, 5)
        service.onStartListening()
        assertEquals(Tile.STATE_INACTIVE, tile.state)
        assertFalse(HandleRecovery.canResume(app))
        assertNull(shadowOf(app).nextStartedService)
        service.onClick()
        assertEquals(Tile.STATE_ACTIVE, tile.state)
        assertTrue(HandleRecovery.canResume(app))
        assertEquals(ArcService::class.java.name, shadowOf(app).nextStartedService?.component?.className)
    }

    // Robolectric 4.16 only routes the Intent overload to the activity.
    @Implements(TileService::class)
    class TileWithPendingIntent : ShadowTileService() {
        @Implementation(minSdk = 34)
        protected fun startActivityAndCollapse(intent: PendingIntent) = intent.send()
    }

    @Test @Config(shadows = [TileWithPendingIntent::class])
    fun firstUseAndMissingOverlayPermissionOpenSetupWithoutEnabling() {
        service.onStartListening()
        for (configured in listOf(false, true)) {
            store.update { it.copy(setup = configured) }
            ShadowSettings.setCanDrawOverlays(!configured)
            service.onClick()
            val target = requireNotNull(shadowOf(app).nextStartedActivity)
            assertEquals(ArcActivity::class.java.name, target.component?.className)
            assertTrue(target.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
            assertEquals(Tile.STATE_INACTIVE, tile.state)
            assertFalse(store.prefs.enabled)
            assertNull(shadowOf(app).nextStartedService)
        }
    }
}
