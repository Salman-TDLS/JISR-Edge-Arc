package com.jisrstudio.edgearc

import android.os.VibrationAttributes
import android.os.Vibrator
import android.provider.Settings
import android.view.View
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 35])
class PanelHapticsTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val motor get() = shadowOf(requireNotNull(app.getSystemService(Vibrator::class.java)))

    @Test fun openAndHoldUseDistinctTouchPulsesOnBothKindsOfMotor() {
        val view = View(app)
        val haptics = PanelHaptics(app)
        val before = shadowOf(view).lastHapticFeedbackPerformed()
        for (adjustable in listOf(true, false)) {
            motor.setHasAmplitudeControl(adjustable)
            haptics.open(view)
            assertArrayEquals(longArrayOf(16L), motor.pattern)
            assertEquals(-1, motor.repeat)
            val attrs = motor.vibrationAttributesFromLastVibration as VibrationAttributes
            assertEquals(VibrationAttributes.USAGE_TOUCH, attrs.usage)
            haptics.hold(view)
            assertArrayEquals(longArrayOf(26L), motor.pattern)
            assertEquals(-1, motor.repeat)
            assertEquals(before, shadowOf(view).lastHapticFeedbackPerformed())
        }
    }

    @Test fun respectsDisabledFeedbackAndMissingMotor() {
        val view = View(app)
        val haptics = PanelHaptics(app)
        view.isHapticFeedbackEnabled = false
        haptics.open(view)
        assertFalse(motor.isVibrating)
        view.isHapticFeedbackEnabled = true
        motor.setHasVibrator(false)
        haptics.hold(view)
        assertFalse(motor.isVibrating)
    }

    @Test @Config(sdk = [31]) @Suppress("DEPRECATION")
    fun android12HonorsSystemTouchPreference() {
        val view = View(app)
        val haptics = PanelHaptics(app)
        Settings.System.putInt(app.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 0)
        haptics.hold(view)
        assertFalse(motor.isVibrating)
        Settings.System.putInt(app.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1)
        haptics.open(view)
        assertTrue(motor.isVibrating)
    }
}
