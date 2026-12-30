package com.jisrstudio.edgearc

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibrationEffect.Composition
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View

/** Prefer a short, device-tuned tick over a sustained buzz. */
internal class PanelHaptics(private val context: Context) {
    // The pulse amplitudes and durations split the two previous settings.
    // Shaped ticks keep their hardware timing and use the same relative gain.
    fun open(view: View) = pulse(view, .44f, 13L, 87, HapticFeedbackConstants.CLOCK_TICK)
    fun hold(view: View) = pulse(view, .72f, 21L, 132, HapticFeedbackConstants.KEYBOARD_TAP)

    private fun effect(motor: Vibrator, scale: Float, duration: Long, strength: Int): VibrationEffect {
        // Unsupported primitives can silently drop a whole composition. Choose
        // one supported by the motor. A click has more weight, so scale it down.
        val primitive = when {
            motor.areAllPrimitivesSupported(Composition.PRIMITIVE_LOW_TICK) -> Composition.PRIMITIVE_LOW_TICK
            motor.areAllPrimitivesSupported(Composition.PRIMITIVE_TICK) -> Composition.PRIMITIVE_TICK
            motor.areAllPrimitivesSupported(Composition.PRIMITIVE_CLICK) -> Composition.PRIMITIVE_CLICK
            else -> null
        }
        if (primitive != null) {
            val intensity = if (primitive == Composition.PRIMITIVE_CLICK) scale * .7f else scale
            return VibrationEffect.startComposition().addPrimitive(primitive, intensity).compose()
        }
        // Fixed-strength motors distinguish the two gestures by duration.
        val amplitude = if (motor.hasAmplitudeControl()) strength else VibrationEffect.DEFAULT_AMPLITUDE
        return VibrationEffect.createOneShot(duration, amplitude)
    }

    @Suppress("DEPRECATION")
    private fun pulse(view: View, scale: Float, duration: Long, strength: Int, fallback: Int) {
        if (!view.isHapticFeedbackEnabled) return
        try {
            // Android 13 and newer apply the user's intensity and on/off settings
            // to USAGE_TOUCH directly. Older releases need an explicit check.
            if (Build.VERSION.SDK_INT < 33 && Settings.System.getInt(context.contentResolver,
                    Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 0) return
            val motor = context.getSystemService(VibratorManager::class.java)?.defaultVibrator
                ?: context.getSystemService(Vibrator::class.java)
            if (motor == null || !motor.hasVibrator()) return
            val effect = effect(motor, scale, duration, strength)
            if (Build.VERSION.SDK_INT >= 33) {
                motor.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
            } else {
                motor.vibrate(effect, AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build())
            }
        } catch (_: RuntimeException) {
            // Use the framework click only if the device rejected the motor request.
            view.performHapticFeedback(fallback)
        }
    }
}
