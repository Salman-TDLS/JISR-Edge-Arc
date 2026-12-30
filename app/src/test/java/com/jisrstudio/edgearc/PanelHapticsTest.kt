package com.jisrstudio.edgearc

import android.os.VibrationAttributes
import android.os.VibrationEffect.Composition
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

    @Test fun openingUsesPreviousHoldTickAndHoldingGivesOneStrongerTick() {
        val view = View(app)
        val low = Composition.PRIMITIVE_LOW_TICK
        val tick = Composition.PRIMITIVE_TICK
        val click = Composition.PRIMITIVE_CLICK
        for (available in listOf(listOf(low, tick, click), listOf(tick, click), listOf(click))) {
            motor.setSupportedPrimitives(available)
            val haptics = PanelHaptics(app)
            val expected = available.first()
            val weight = if (expected == click) .7f else 1f
            haptics.open(view)
            val open = motor.primitiveSegmentsInPrimitiveEffects.single()
            assertEquals(expected, open.id)
            assertEquals(.72f * weight, open.scale, .001f)
            assertEquals(0, open.delay)
            haptics.hold(view)
            val hold = motor.primitiveSegmentsInPrimitiveEffects.single()
            assertEquals(expected, hold.id)
            assertEquals(.95f * weight, hold.scale, .001f)
            assertEquals(0, hold.delay)
            val attrs = motor.vibrationAttributesFromLastVibration as VibrationAttributes
            assertEquals(VibrationAttributes.USAGE_TOUCH, attrs.usage)
        }
    }

    @Test fun unsupportedPrimitivesFallBackToDistinctShortPulsesOnBothKindsOfMotor() {
        val view = View(app)
        val haptics = PanelHaptics(app)
        val before = shadowOf(view).lastHapticFeedbackPerformed()
        motor.setSupportedPrimitives(emptyList())
        for (adjustable in listOf(true, false)) {
            motor.setHasAmplitudeControl(adjustable)
            haptics.open(view)
            assertArrayEquals(longArrayOf(21L), motor.pattern)
            assertEquals(-1, motor.repeat)
            val attrs = motor.vibrationAttributesFromLastVibration as VibrationAttributes
            assertEquals(VibrationAttributes.USAGE_TOUCH, attrs.usage)
            haptics.hold(view)
            assertArrayEquals(longArrayOf(28L), motor.pattern)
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
