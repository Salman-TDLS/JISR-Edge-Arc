package com.jisrstudio.edgearc

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** The flat side stays flush with either edge. The fine rim keeps the tab legible on dark apps. */
internal class EdgeTab {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun draw(canvas: Canvas, edge: Float, y: Float, sign: Float, depth: Float, length: Float,
             reveal: Float = 1f) {
        if (reveal <= 0f) return
        val save = canvas.save()
        canvas.translate(edge, y)
        canvas.scale(sign, 1f)
        val half = length * (.32f + .18f * reveal)
        // Clip at the safe edge so a cutout or a navigation bar can't expose the other half.
        canvas.clipRect(0f, -half, depth, half)
        canvas.translate(-depth * (1f - reveal), 0f)
        fun layer(width: Float, height: Float, color: Int) {
            paint.color = color
            paint.alpha = (paint.alpha * reveal).roundToInt()
            canvas.drawRoundRect(-width, -height, width, height, width, width, paint)
        }
        layer(depth, half, 0xff93989c.toInt())
        val rim = depth * .12f
        layer(depth-rim, half-rim, 0xff42464b.toInt())
        canvas.restoreToCount(save)
    }
}

/** Drawing primitives for the overlay. Positions, icon sides and text widths are in pixels. */
class ArcPaint(val context: Context) {
    private val density = context.resources.displayMetrics.density
    private val bounds = RectF()
    private val art = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val cream = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xfffcfaf4.toInt()
        setShadowLayer(4f * density, 0f, 2f * density, 0x330f1f54)
    }
    private val cross = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xff2c5141.toInt()
        strokeCap = Paint.Cap.ROUND
    }
    private val arrow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL_AND_STROKE
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 1.5f * density
        setShadowLayer(2f * density, 0f, density, 0xa8102e24.toInt())
    }
    private val triangle = Path().apply {
        // Rotate the equilateral triangle around its centroid at the tap point.
        val halfSide = 7f * density
        val inradius = halfSide / sqrt(3f)
        moveTo(-halfSide, -inradius)
        lineTo(halfSide, -inradius)
        lineTo(0f, 2f * inradius)
        close()
    }

    // The catalog rasterizes every launcher and folder icon on its worker thread.
    // Draw those pixels directly so bounds, filters and alpha on shared icons stay intact.
    private var lastSource: Drawable? = null
    private var lastCopy: Drawable? = null

    fun icon(c: Canvas, entry: Entry, x: Float, y: Float, size: Float, opacity: Float) {
        if (size <= 0f || opacity <= 0f) return
        val half = size * .5f
        bounds.set(x - half, y - half, x + half, y + half)
        val alpha = (255f * opacity.coerceIn(0f, 1f)).roundToInt()
        val source = entry.icon
        if (source is BitmapDrawable) {
            art.alpha = alpha
            c.drawBitmap(source.bitmap, null, bounds, art)
            return
        }
        // Only needed for custom drawables supplied outside the normal catalog.
        if (lastSource !== source) {
            lastSource = source
            lastCopy = source.constantState?.newDrawable(context.resources)?.mutate()
        }
        val copy = lastCopy ?: return
        copy.setBounds(bounds.left.roundToInt(), bounds.top.roundToInt(),
            bounds.right.roundToInt(), bounds.bottom.roundToInt())
        copy.alpha = alpha
        copy.draw(c)
    }

    fun close(c: Canvas, x: Float, y: Float, size: Float, circle: Boolean, opacity: Float = 1f) {
        if (size <= 0f || opacity <= 0f) return
        cream.alpha = (255 * opacity).roundToInt()
        cross.alpha = cream.alpha
        val half = size * .5f
        val radius = if (circle) half else size * .3f
        c.drawRoundRect(x - half, y - half, x + half, y + half, radius, radius, cream)
        val arm = size * .163f
        cross.strokeWidth = size * .054f
        c.drawLine(x - arm, y - arm, x + arm, y + arm, cross)
        c.drawLine(x - arm, y + arm, x + arm, y - arm, cross)
    }

    private class Fit(val width: Float, val text: String)

    private inner class Labels(sp: Float) {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            textSize = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, sp, context.resources.displayMetrics
            )
            color = Color.WHITE
            setShadowLayer(3f * this@ArcPaint.density, 0f, this@ArcPaint.density, 0xb009142a.toInt())
        }
        val baseline = -(paint.ascent() + paint.descent()) * .5f
        private val fitted = object : LinkedHashMap<String, Fit>(32, .75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Fit>?) = size > 64
        }

        fun fit(text: String, width: Float): String {
            val cached = fitted[text]
            if (cached != null && cached.width == width) return cached.text
            val result = TextUtils.ellipsize(text, paint, width, TextUtils.TruncateAt.END).toString()
            fitted[text] = Fit(width, result)
            return result
        }
    }

    private val normalLabels = Labels(14f)
    private val smallLabels = Labels(12f)

    fun label(c: Canvas, text: String, edge: Float, y: Float, maxWidth: Float,
              alignRight: Boolean, small: Boolean, opacity: Float = 1f) {
        if (maxWidth <= 0f || text.isEmpty()) return
        val labels = if (small) smallLabels else normalLabels
        labels.paint.alpha = (255 * opacity.coerceIn(0f, 1f)).roundToInt()
        labels.paint.textAlign = if (alignRight) Paint.Align.RIGHT else Paint.Align.LEFT
        c.drawText(labels.fit(text, maxWidth), edge, y + labels.baseline, labels.paint)
    }

    fun tip(c: Canvas, x: Float, y: Float, rotation: Float, pressed: Boolean, opacity: Float = 1f) {
        arrow.alpha = (255 * opacity.coerceIn(0f, 1f)).roundToInt()
        val save = c.save()
        c.translate(x, y)
        c.rotate(rotation)
        // Scale the whole symbol (including the stroke), leaving the tap target unchanged.
        val scale = if (pressed) .63f else .70f
        c.scale(scale, scale)
        c.drawPath(triangle, arrow)
        c.restoreToCount(save)
    }

    // Keep the original 36-unit icon coordinates and pivot the lid at its left end.
    private val basket = Path().apply {
        moveTo(7.5f, 10.5f)
        lineTo(9f, 29f)
        quadTo(9.25f, 32.2f, 12.5f, 32.2f)
        lineTo(23.5f, 32.2f)
        quadTo(26.75f, 32.2f, 27f, 29f)
        lineTo(28.5f, 10.5f)
        moveTo(14.3f, 15f)
        lineTo(14.9f, 26f)
        moveTo(21.7f, 15f)
        lineTo(21.1f, 26f)
    }
    private val lid = Path().apply {
        moveTo(4.5f, 9f)
        lineTo(31.5f, 9f)
        moveTo(12f, 9f)
        lineTo(12.6f, 6f)
        quadTo(13f, 4f, 15.2f, 4f)
        lineTo(20.8f, 4f)
        quadTo(23f, 4f, 23.4f, 6f)
        lineTo(24f, 9f)
    }
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 2.55f
        setShadowLayer(4.5f, 0f, 3f, 0x77001132)
    }

    fun bin(c: Canvas, x: Float, y: Float, opened: Float) {
        val t = opened.coerceIn(0f, 1f)
        outline.color = Color.rgb(255, 255 - (136 * t).roundToInt(), 255 - (150 * t).roundToInt())
        val save = c.save()
        c.translate(x, y)
        val scale = density * (24f / 36f) * (1f + .16f * t)
        c.scale(scale, scale)
        c.translate(-18f, -18f)
        c.drawPath(basket, outline)
        // At full opening, the highest stroked point sits 21.34dp above center.
        c.translate(-t, -t)
        c.rotate(-38f * t, 5f, 9f)
        c.drawPath(lid, outline)
        c.restoreToCount(save)
    }
}
