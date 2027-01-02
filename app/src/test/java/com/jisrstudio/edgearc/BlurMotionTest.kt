package com.jisrstudio.edgearc

import android.animation.ValueAnimator
import android.os.Looper
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 35])
class BlurMotionTest {
    private var frames = 0
    private val motion = BlurMotion { frames++ }

    private fun entry() = BlurMotion::class.java.getDeclaredField("opening").apply {
        isAccessible = true
    }.get(motion) as ValueAnimator

    @Test fun blurEasesFromClearToTheExistingMaximumWithTheIconSlide() {
        motion.open(true)
        val opening = entry()
        assertEquals(430L, opening.duration)
        assertEquals(0f, motion.strength, 0f)
        opening.currentPlayTime = 107
        assertTrue(motion.strength in 0.14f..0.17f)
        opening.currentPlayTime = 215
        assertEquals(.5f, motion.strength, .001f)
        opening.currentPlayTime = 323
        assertTrue(motion.strength in 0.83f..0.86f)
        opening.end()
        assertEquals(1f, motion.strength, 0f)
        motion.dismiss(.5f)
        assertEquals(.5f, motion.strength, 0f)
        motion.dismiss(1f)
        assertEquals(0f, motion.strength, 0f)
    }

    @Test fun outsideTapReversesFromTheCurrentRadiusAndCannotResumeEntry() {
        motion.open(true)
        val opening = entry()
        opening.currentPlayTime = 150
        val before = motion.strength
        assertTrue(before > 0f && before < .5f)
        motion.dismiss(0f)
        assertFalse(opening.isStarted)
        assertEquals(before, motion.strength, 0f)
        motion.dismiss(.5f)
        val count = frames
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
        assertEquals(count, frames)
        assertEquals(before * .5f, motion.strength, .001f)
        motion.dismiss(1f)
        assertEquals(0f, motion.strength, 0f)
    }

    @Test fun protectionClearsImmediatelyAndANewOpeningStartsAtZero() {
        motion.open(true)
        val previous = entry()
        previous.currentPlayTime = 300
        motion.reset()
        assertFalse(previous.isStarted)
        assertEquals(0f, motion.strength, 0f)
        motion.open(false)
        val count = frames
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
        assertEquals(count, frames)
        assertEquals(0f, motion.strength, 0f)
        motion.open(true)
        assertNotSame(previous, entry())
        assertEquals(0f, motion.strength, 0f)
        entry().end()
        assertEquals(1f, motion.strength, 0f)
    }
}
