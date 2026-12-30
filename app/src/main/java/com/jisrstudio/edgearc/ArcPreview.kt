package com.jisrstudio.edgearc

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.text.TextUtils
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import kotlin.math.abs
import kotlin.math.roundToInt

/** The settings preview also positions the real handle, even when the service is off. */
internal class ArcPreview(
    context: Context,
    private val store: Store,
    private val welcome: Boolean
) : View(context) {
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private var sky: Shader? = null
    private var icons = emptyList<Pair<String, Drawable>>()

    private var dragging = false
    private var leftEdge = false
    private var handle = .56f
    private var startY = 0f

    init {
        if (welcome) importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        else {
            isFocusable = true
            isClickable = true
            contentDescription = context.getString(R.string.ui_handle)
        }
        background = context.surface(Ui.sage, if (welcome) 26 else 14)
        clipToOutline = true
        bindStore(store) {
            if (!dragging) syncPosition()
            val entries = if (welcome) store.choices.take(4)
                else store.prefs.pins.map(store::entry)
            icons = entries.map { entry ->
                entry.label to (entry.icon.constantState?.newDrawable(resources) ?: entry.icon)
            }
            invalidate()
        }
    }

    private fun syncPosition() {
        leftEdge = store.prefs.left
        handle = store.prefs.height
        if (!welcome) {
            val side = context.getString(if (leftEdge) R.string.ui_left else R.string.ui_right)
            stateDescription = side + ", " + java.text.NumberFormat.getPercentInstance().format(handle)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (welcome || height == 0) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // Only capture a drag starting near the handle, keeping the page scrollable.
                val x = if (leftEdge) 0f else width.toFloat()
                if (abs(event.x - x) > context.dp(48) ||
                    abs(event.y - height * handle) > context.dp(36)) return false
                parent.requestDisallowInterceptTouchEvent(true)
                startY = event.y
                dragging = true
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                if (!dragging) return false
                leftEdge = event.x < width * .5f
                handle = (store.prefs.height + (event.y-startY)/height).coerceIn(.38f, .66f)
                invalidate()
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    dragging = false
                    parent.requestDisallowInterceptTouchEvent(false)
                    if (store.prefs.left == leftEdge && abs(handle - store.prefs.height) < .008f)
                        performClick()
                    else store.update { it.copy(left = leftEdge, height = handle) }
                }
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                dragging = false
                parent.requestDisallowInterceptTouchEvent(false)
                syncPosition()
                invalidate()
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        if (welcome) return false
        super.performClick()
        store.update { it.copy(left = !it.left) }
        return true
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        if (welcome) return
        info.className = "android.widget.SeekBar"
        info.rangeInfo = AccessibilityNodeInfo.RangeInfo(
            AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, 38f, 66f, (handle*100).roundToInt().toFloat())
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS)
        if (handle < .66f) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
        if (handle > .38f) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        if (welcome) return super.performAccessibilityAction(action, arguments)
        val value = when (action) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> handle + .02f
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> handle - .02f
            AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id -> {
                val key = AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE
                if (arguments == null || !arguments.containsKey(key)) return false
                arguments.getFloat(key) / 100f
            }
            else -> return super.performAccessibilityAction(action, arguments)
        }
        if (!value.isFinite()) return false
        store.update { it.copy(height = value.coerceIn(.38f, .66f)) }
        return true
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (h > 0) sky = LinearGradient(0f, 0f, 0f, h.toFloat(),
            intArrayOf(0xff789b90.toInt(), 0xfff5c893.toInt(), 0xffbc8466.toInt()),
            floatArrayOf(0f, .61f, 1f), Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val prefs = store.prefs
        brush.shader = sky
        canvas.drawPaint(brush)
        brush.shader = null
        brush.color = 0xffffebbb.toInt()
        canvas.drawCircle(if (leftEdge) w*.73f else w*.27f, h*.4f, h*.107f, brush)
        // Layered hills keep the preview independent of wallpaper permissions.
        fun hill(edge: Float, arc: Float, end: Float, color: Int) {
            brush.color = color
            val path = Path()
            path.moveTo(0f, h*edge)
            path.cubicTo(w*.36f, h*arc, w*.72f, h*(end+.22f), w, h*end)
            path.lineTo(w, h)
            path.lineTo(0f, h)
            path.close()
            canvas.drawPath(path, brush)
        }
        hill(.59f, .22f, .48f, 0xffa19e79.toInt())
        hill(.56f, 1.03f, .38f, 0xff668477.toInt())
        hill(.72f, .54f, .68f, 0xff3b6458.toInt())
        hill(.8f, 1.11f, .56f, 0xff294e47.toInt())
        val y = if (welcome) h*.5f else handle*h
        val d = minOf(h / 396f, y / 192f, (h - y) / 192f)
        val arc = ArcGeometry(0f, 0f, w, h, d, leftEdge, y)
        if (prefs.panel) {
            brush.color = 0x7620352d
            canvas.drawCircle(arc.x, arc.y, arc.radius + 37*d, brush)
        }
        if (prefs.line) {
            brush.color = 0xbaf8fbf0.toInt()
            brush.style = Paint.Style.STROKE
            brush.strokeWidth = 2*d
            canvas.drawCircle(arc.x, arc.y, arc.radius, brush)
            brush.style = Paint.Style.FILL
        }
        brush.color = Ui.card
        val bar = context.dp(2).toFloat()
        val center = arc.x + arc.sign * 3*bar
        canvas.drawRoundRect(center - bar, y - 10*bar, center + bar, y + 10*bar, bar, bar, brush)
        val spots = arc.roots(icons.size)
        val radius = (if (icons.size <= 4) 27f else 23f)*d
        text.textSize = h * .043f
        text.color = Ui.card
        text.textAlign = if (leftEdge) Paint.Align.LEFT else Paint.Align.RIGHT
        text.setShadowLayer(3*d, 0f, d, 0xff152b23.toInt())
        icons.forEachIndexed { index, (title, icon) ->
            val (x, y) = spots[index]
            icon.setBounds((x-radius).roundToInt(), (y-radius).roundToInt(),
                (x+radius).roundToInt(), (y+radius).roundToInt())
            icon.draw(canvas)
            if (prefs.names) {
                val margin = radius + 9*d
                val space = (w - arc.radius - margin - 12*d).coerceAtLeast(0f)
                val label = TextUtils.ellipsize(title, text, space, TextUtils.TruncateAt.END)
                canvas.drawText(label.toString(), x + arc.sign*margin, y - (text.descent()+text.ascent())/2f, text)
            }
        }
    }
}

