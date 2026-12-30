package com.jisrstudio.edgearc

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View

/** Short, single pulses for the overlay, including when the handle lacks window focus. */
internal class PanelHaptics(private val context: Context) {
    fun open(view: View) = pulse(view, 16L, 110, HapticFeedbackConstants.VIRTUAL_KEY)
    fun hold(view: View) = pulse(view, 26L, 168, HapticFeedbackConstants.LONG_PRESS)

    @Suppress("DEPRECATION")
    private fun pulse(view: View, duration: Long, strength: Int, fallback: Int) {
        if (!view.isHapticFeedbackEnabled) return
        try {
            // Android 13 and newer apply the user's intensity and on/off settings
            // to USAGE_TOUCH directly. Older releases need an explicit check.
            if (Build.VERSION.SDK_INT < 33 && Settings.System.getInt(context.contentResolver,
                    Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 0) return
            val motor = context.getSystemService(VibratorManager::class.java)?.defaultVibrator
                ?: context.getSystemService(Vibrator::class.java)
            if (motor == null || !motor.hasVibrator()) return
            // On fixed-strength motors the longer hold pulse still feels distinct.
            val amplitude = if (motor.hasAmplitudeControl()) strength else VibrationEffect.DEFAULT_AMPLITUDE
            val effect = VibrationEffect.createOneShot(duration, amplitude)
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
