package com.jisrstudio.edgearc

import android.app.KeyguardManager
import android.app.Service
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Looper
import android.os.PowerManager
import android.view.Display
import android.view.View
import android.view.WindowManager.LayoutParams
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
class UnlockServiceTest {
    @Test fun lockedServiceReturnsToOneUsableTabWithoutLaunchingSettings() {
        val app = RuntimeEnvironment.getApplication()
        val lock = shadowOf(requireNotNull(app.getSystemService(KeyguardManager::class.java)))
        val power = shadowOf(requireNotNull(app.getSystemService(PowerManager::class.java)))
        val display = requireNotNull(app.getSystemService(DisplayManager::class.java)).getDisplay(Display.DEFAULT_DISPLAY)
        val main = shadowOf(Looper.getMainLooper())
        fun send(action: String) {
            app.sendBroadcast(Intent(action))
            main.idle()
        }

        ShadowSettings.setCanDrawOverlays(true)
        Store.get(app).update { it.copy(setup = true, enabled = true, hideBanking = false) }
        power.setIsInteractive(true)
        shadowOf(requireNotNull(display)).setState(Display.STATE_ON)
        lock.setKeyguardLocked(false)
        val controller = Robolectric.buildService(ArcService::class.java).create()
        val service = controller.get()
        try {
            assertEquals(Service.START_STICKY, service.onStartCommand(Intent(app, ArcService::class.java), 0, 1))
            main.idle()
            val field = ArcService::class.java.getDeclaredField("root").apply { isAccessible = true }
            val view = field.get(service) as ArcView
            assertTrue(view.isShown)
            val surface = view.rootView
            repeat(3) { cycle ->
                if (cycle == 1) view.performLongClick() else view.performClick()
                // Lock once during entry, then exercise quick settings and a completed entry.
                main.idleFor(Duration.ofMillis(if (cycle == 0) 180L else 500L))
                assertSame(surface, view.rootView)
                val open = surface.layoutParams as LayoutParams
                assertEquals(LayoutParams.TYPE_APPLICATION_OVERLAY, open.type)
                assertTrue(open.blurBehindRadius > 0)
                assertTrue(open.flags and LayoutParams.FLAG_BLUR_BEHIND != 0)
                if (cycle != 0) service.setDismissProgress(.6f)
                lock.setKeyguardLocked(true)
                send(Intent.ACTION_SCREEN_OFF)
                assertFalse(view.isShown)
                send(Intent.ACTION_SCREEN_ON)
                send(Intent.ACTION_USER_PRESENT)
                main.idleFor(Duration.ofMillis(50))
                assertFalse(view.isShown)
                lock.setKeyguardLocked(false)
                main.idleFor(Duration.ofMillis(600))
                assertSame(view, field.get(service))
                assertTrue(view.isShown)
                val params = view.rootView.layoutParams as LayoutParams
                assertTrue(params.width > 0 && params.height > 0)
                assertEquals(0, params.blurBehindRadius)
                assertEquals(0, params.flags and LayoutParams.FLAG_BLUR_BEHIND)
                assertEquals(1f, params.alpha, 0f)
                assertEquals(0, params.flags and LayoutParams.FLAG_NOT_TOUCHABLE)
                assertTrue(Store.get(app).prefs.enabled)
                assertNull(shadowOf(app).nextStartedActivity)
            }
        } finally {
            controller.destroy()
        }
    }
}
