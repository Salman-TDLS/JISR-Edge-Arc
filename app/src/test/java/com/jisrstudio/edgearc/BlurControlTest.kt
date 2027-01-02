package com.jisrstudio.edgearc

import android.view.View
import android.view.ViewGroup
import android.widget.SeekBar
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 35], qualifiers = "en-w360dp-h800dp-mdpi")
class BlurControlTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val store get() = Store.get(app)

    private fun View.walk(): List<View> = if (this is ViewGroup)
        listOf(this) + (0 until childCount).flatMap { getChildAt(it).walk() } else listOf(this)

    @Test fun appearanceKeepsThePreviewWithoutManualBlurControlsOrWarnings() {
        val page = settingsPage(app, store, {}, {}, {}).walk()
        assertEquals(1, page.filterIsInstance<ArcPreview>().size)
        assertFalse(page.any { it is SeekBar })
        assertFalse(page.filterIsInstance<TextView>().any { it.text.contains("blur", ignoreCase = true) })
        assertFalse(page.any { it.contentDescription?.contains("blur", ignoreCase = true) == true })
    }

    @Test fun upgradingDiscardsOldBlurOverridesAndPreservesOtherSettings() {
        val disk = app.arcPreferences()
        disk.edit().putInt("blurPercent", 0).putBoolean("windowBlur", true)
            .putBoolean("left", true).putBoolean("names", false).apply()

        assertTrue(store.prefs.left)
        assertFalse(store.prefs.names)
        assertFalse(disk.contains("blurPercent"))
        assertFalse(disk.contains("windowBlur"))

        store.update { it.copy(panel = false) }
        assertFalse(disk.getBoolean("panel", true))
        assertFalse(disk.contains("blurPercent"))
        assertFalse(disk.contains("windowBlur"))
    }
}
