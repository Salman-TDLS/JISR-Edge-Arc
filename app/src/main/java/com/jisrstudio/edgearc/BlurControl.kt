package com.jisrstudio.edgearc

import android.content.Context
import android.content.res.ColorStateList
import android.widget.LinearLayout
import android.widget.SeekBar
import java.text.NumberFormat

/** Keep the sample responsive without writing preferences on every touch event. */
internal class BlurControl(context: Context, store: Store, preview: ArcPreview? = null) :
    LinearLayout(context) {
    init {
        orientation = VERTICAL
        val side = context.dp(15)
        val value = context.caption(size = 14, color = Ui.teal, bold = true)
        addView(context.row().apply {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            setPaddingRelative(side, context.dp(12), side, 0)
            fill(context.caption(R.string.blur_title))
            addView(value)
        }, Ui.match, Ui.wrap)
        val slider = SeekBar(context).apply {
            contentDescription = context.getString(R.string.blur_title)
            max = 100
            thumbTintList = ColorStateList.valueOf(Ui.teal)
            progressTintList = thumbTintList
            progressBackgroundTintList = ColorStateList.valueOf(Ui.sage)
            minimumHeight = context.dp(48)
        }
        addView(slider, Ui.match, Ui.wrap)

        val format = NumberFormat.getPercentInstance()
        var dragging = false
        fun show(percent: Int) {
            val label = if (percent == 0) context.getString(R.string.blur_off)
                else format.format(percent / 100.0)
            value.text = label
            slider.stateDescription = label
        }
        bindStore(store) {
            if (!dragging) {
                slider.progress = store.prefs.blurPercent
                show(slider.progress)
            }
        }
        slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onStartTrackingTouch(bar: SeekBar) { dragging = true }

            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                show(progress)
                if (dragging) preview?.sampleBlur(progress)
                // Keyboard and accessibility changes do not send a touch-stop event.
                else store.update { it.copy(blurPercent = progress) }
            }

            override fun onStopTrackingTouch(bar: SeekBar) {
                dragging = false
                store.update { it.copy(blurPercent = bar.progress) }
                preview?.sampleBlur(null)
            }
        })
    }
}
