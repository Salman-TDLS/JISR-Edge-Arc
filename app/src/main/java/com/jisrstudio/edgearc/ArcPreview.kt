package com.jisrstudio.edgearc

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RenderEffect
import android.graphics.RenderNode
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
    private val welcome: Boolean,
    private val compact: Boolean = false
) : View(context) {
    private val tab = EdgeTab()
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private var sky: Shader? = null
    private var icons = emptyList<Pair<String, Drawable>>()
    private val landscape by lazy { RenderNode("Appearance landscape") }
    private var landscapeLeft = false
    private var samplePercent: Int? = null
    private var lastSigma = 0f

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
            val visible = if (compact) entries.take(3) else entries
            icons = visible.map { entry ->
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
        if (w <= 0 || h <= 0) return
        sky = if (compact) LinearGradient(0f, 0f, w * .86f, h * 1.1f,
            intArrayOf(0xff2c5141.toInt(), 0xff809c8f.toInt(), 0xffdba88e.toInt(),
                0xff668774.toInt(), 0xff293c34.toInt()),
            floatArrayOf(0f, .32f, .48f, .65f, 1f), Shader.TileMode.CLAMP)
        else LinearGradient(0f, 0f, 0f, h.toFloat(),
            intArrayOf(0xff789b90.toInt(), 0xfff5c893.toInt(), 0xffbc8466.toInt()),
            floatArrayOf(0f, .61f, 1f), Shader.TileMode.CLAMP)
    }

    fun sampleBlur(percent: Int?) {
        samplePercent = percent
        invalidate()
    }

    private fun drawLandscape(canvas: Canvas, w: Float, h: Float) {
        brush.alpha = 255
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
    }

    // Only our illustration is in this display list. The tab, text and pins stay sharp.
    private fun drawBackdrop(canvas: Canvas, w: Float, h: Float) {
        if (!canvas.isHardwareAccelerated) {
            // Software rendering skips clipToOutline.
            val corner = context.dp(if (welcome) 26 else 14).toFloat()
            canvas.clipPath(Path().apply { addRoundRect(0f, 0f, w, h, corner, corner, Path.Direction.CW) })
        }
        if (welcome || !canvas.isHardwareAccelerated) {
            drawLandscape(canvas, w, h)
            return
        }
        val node = landscape
        if (node.setPosition(0, 0, width, height) || !node.hasDisplayList() || landscapeLeft != leftEdge) {
            val background = node.beginRecording()
            try {
                drawLandscape(background, w, h)
            } finally {
                node.endRecording()
            }
            landscapeLeft = leftEdge
        }
        val percent = samplePercent ?: store.prefs.blurPercent
        val sigma = PanelWindow.scaledRadius(minOf(width, height), percent) * .5f
        if (lastSigma != sigma) {
            node.setRenderEffect(if (sigma == 0f) null
                else RenderEffect.createBlurEffect(sigma, sigma, Shader.TileMode.CLAMP))
            lastSigma = sigma
        }
        canvas.drawRenderNode(node)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val prefs = store.prefs
        drawBackdrop(canvas, w, h)
        if (compact) {
            drawMiniature(canvas, w, h)
            return
        }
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
        tab.draw(canvas, arc.x, y, arc.sign, PanelWindow.TAB_WIDTH*d, PanelWindow.TAB_LENGTH*d)
        val radius = (if (icons.size <= 4) 27f else 23f)*d
        drawIcons(canvas, arc.roots(icons.size), radius, radius + 9*d,
            h * .043f, 12*d, d)
    }

    // Same 110 × 138 composition as the simulator, using the user's first three pins.
    private fun drawMiniature(canvas: Canvas, w: Float, h: Float) {
        val d = w / 110f
        val cy = h / 2
        val sign = if (leftEdge) 1f else -1f
        val edge = if (leftEdge) 0f else w
        val cx = edge - sign * 19*d
        val radius = 60*d
        val start = if (leftEdge) -47f else 133f
        fun stroke(color: Int, thickness: Float) {
            brush.style = Paint.Style.STROKE
            brush.strokeCap = Paint.Cap.ROUND
            brush.color = color
            brush.strokeWidth = thickness*d
            canvas.drawArc(cx-radius, cy-radius, cx+radius, cy+radius, start, 94f, false, brush)
            brush.style = Paint.Style.FILL
        }
        if (store.prefs.panel) stroke(0x4dffffff, 33f)
        if (store.prefs.line) stroke(0xbdffffff.toInt(), 1.2f)
        tab.draw(canvas, edge, handle*h, sign, 2.5f*d, 32*d)
        val spots = List(icons.size) { i ->
            val offset = i - (icons.size - 1) / 2f
            val angle = Math.toRadians(47.0 * offset)
            Spot(cx + sign * radius * kotlin.math.cos(angle).toFloat(),
                cy + radius * kotlin.math.sin(angle).toFloat())
        }
        drawIcons(canvas, spots, 11.5f*d, 16*d, 7.6f*d, 5*d, d)
    }

    private fun drawIcons(canvas: Canvas, spots: List<Spot>, radius: Float,
                          margin: Float, labelSize: Float, inset: Float, d: Float) {
        text.textSize = labelSize
        text.color = Ui.card
        text.textAlign = if (leftEdge) Paint.Align.LEFT else Paint.Align.RIGHT
        text.setShadowLayer(3*d, 0f, d, 0xff152b23.toInt())
        icons.forEachIndexed { index, (title, icon) ->
            val (x, y) = spots[index]
            icon.setBounds((x-radius).roundToInt(), (y-radius).roundToInt(),
                (x+radius).roundToInt(), (y+radius).roundToInt())
            icon.draw(canvas)
            if (store.prefs.names) {
                val space = ((if (leftEdge) width-x else x) - margin - inset).coerceAtLeast(0f)
                val label = TextUtils.ellipsize(title, text, space, TextUtils.TruncateAt.END)
                val tx = if (leftEdge) x + margin else x - margin
                canvas.drawText(label.toString(), tx, y - (text.descent()+text.ascent())/2f, text)
            }
        }
    }
}

