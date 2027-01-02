package com.jisrstudio.edgearc

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.text.TextPaint
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import kotlin.math.*

interface ArcHost {
    fun expand()
    fun collapse()
    fun setDismissProgress(progress: Float) {}
    fun position(left: Boolean, height: Float)
    fun launch(item: Entry)
    fun info(item: Entry)
    fun openManager()
}

/**
 * A single input surface survives the resize from handle to panel. All gesture state
 * lives here, independently of animation frames and of the installed-app scanner.
 */
class ArcView(context: Context, private val host: ArcHost) : FrameLayout(context) {
    private val store = Store.get(context)
    private val prefs get() = store.prefs
    private var pins = prefs.pins.map(store::entry)
    private val wm = context.getSystemService(WindowManager::class.java)!!
    private val d = resources.displayMetrics.density
    private val slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val holdTime = ViewConfiguration.getLongPressTimeout().toLong()
    private val haptics = PanelHaptics(context)
    private val art = ArcPaint(context)
    private val handleMotion = HandleMotion(this)
    private val entrance = PathInterpolator(.23f, .42f, .26f, 1f)
    private val ease = PathInterpolator(.2f, .72f, .25f, 1f)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val words = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textSize = 15 * d * resources.configuration.fontScale.coerceAtMost(1.35f)
    }
    private val scene = object : View(context) {
        override fun onDraw(canvas: Canvas) = drawScene(canvas)
    }

    private enum class Role { HANDLE, APP, CHILD, EARLIER, LATER, ADD, MOVE, INFO, REMOVE, UNDO }
    private data class Hit(val role: Role, val at: Spot, val label: String,
                           val index: Int = -1, val halfWidth: Float = 0f)
    private enum class Mode { EDGE, HEIGHT, SWEEP, PRESS, PULL, SLIDE, WAIT }
    private class Finger(val id: Int, val origin: Spot, val hit: Hit?, var mode: Mode) {
        var moved = false
        var slide: Slide? = null
        var stopping = false
        var aimed = false
        var current = origin
    }
    private var finger: Finger? = null
    private var hovered: Hit? = null
    private var pickup: Pickup? = null
    private var slots: DragSlots? = null
    private class Landing(val index: Int, val start: Pickup) {
        val animator = ValueAnimator.ofFloat(0f, 1f)
    }
    private var landing: Landing? = null
    private var expanded = false
    private var dismissAnim: ValueAnimator? = null
    private lateinit var g: ArcGeometry
    private var displayHeight = 1f
    private var initialHeight = 0f
    private var yFraction = prefs.height
    private var roots = emptyList<Spot>()
    private var hits = emptyList<Hit>()
    private var folder = -1
    // Retain only the painted frame on close. The main arc becomes interactive at once.
    private class FolderFrame(val index: Int, val apps: List<Entry>, val fan: Fan,
                            val offset: Float, val controls: List<Hit>)
    private var folderFrame: FolderFrame? = null
    private var folderAmount = 0f
    private var folderAnim: ValueAnimator? = null
    private var menu = -1
    private var moving = -1
    private var notice = 0
    private var sheet: View? = null
    private var routingSheet = false
    private var offset = 0f
    private var pending = 0
    private var slideAnim: ValueAnimator? = null
    private var travel: ValueAnimator? = null
    private var oldAngles = emptyMap<String,Float>()
    private var progress = 1f
    private var lidAnim: ValueAnimator? = null
    private var lid = 0f
    private var releaseBack: (() -> Unit)? = null
    private val folderApps get() = pins.getOrNull(folder)?.children.orEmpty()
    private val fan get() = g.fan(roots[folder].angle, folderApps.size)
    private val maxOffset get() = if (folder in roots.indices) (folderApps.size - fan.count).coerceAtLeast(0) else 0
    private val handle get() = Spot(g.x + PanelWindow.HANDLE_WIDTH * .5f * d * g.sign, g.y)
    private val clearNotice = Runnable { notice = 0; rebuild() }
    private val hold = Runnable { longPress() }
    private fun string(id: Int) = context.getString(id)

    init {
        addView(scene, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        contentDescription = string(R.string.arc_handle)
        isClickable = true
        isFocusable = true
        setOnLongClickListener { if (!expanded) showQuick(); true }
    }

    override fun performClick(): Boolean {
        super.performClick()
        if (!expanded) open(true)
        return true
    }

    private fun measureScreen() {
        val m = wm.currentWindowMetrics
        val bars = m.windowInsets.getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or
                WindowInsets.Type.mandatorySystemGestures())
        displayHeight = m.bounds.height().toFloat()
        g = ArcGeometry(bars.left.toFloat(), bars.top.toFloat(), (m.bounds.width() - bars.right).toFloat(),
            displayHeight - bars.bottom, d, prefs.left, prefs.height * displayHeight)
        initialHeight = g.y
        yFraction = prefs.height
    }

    private fun open(measure: Boolean = false, signal: Boolean = true) {
        if (expanded) return
        if (measure || !::g.isInitialized) measureScreen()
        expanded = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        host.expand()
        if (signal) {
            haptics.open(this)
            handleMotion.open()
        }
        invalidate()
        if (Build.VERSION.SDK_INT >= 33) {
            findOnBackInvokedDispatcher()?.let { dispatcher ->
                val cb = OnBackInvokedCallback { back() }
                dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb)
                releaseBack = { dispatcher.unregisterOnBackInvokedCallback(cb) }
            }
        }
        rebuild()
        // Leave the display list intact across ACTION_UP. Only the window entry starts this animation.
        if (ValueAnimator.areAnimatorsEnabled()) {
            scene.translationX = -g.sign * 32 * d
            scene.alpha = .16f
            scene.animate().alpha(1f).translationX(0f).setDuration(PanelWindow.OPEN_MS).setInterpolator(entrance).start()
        }
    }

    private fun showQuick() {
        if (!expanded) open(measure = true, signal = false)
        handleMotion.release()
        clearModes()
        removeTargets()
        scene.visibility = INVISIBLE
        val panel = quickPanel(context, store) { reset(); host.openManager() }
        sheet = panel
        hideTab(true) {}
        addView(panel, LayoutParams(min(340 * d, g.w - 32 * d).roundToInt(),
            LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply {
            setMargins(g.l.roundToInt(), (g.t+8*d).roundToInt(),
                (wm.currentWindowMetrics.bounds.width()-g.r).roundToInt(), (displayHeight-g.b+8*d).roundToInt())
        })
    }

    private fun clearModes() {
        removeCallbacks(hold)
        removeCallbacks(clearNotice)
        // Cancel synchronously without letting a stale end callback access a changed catalog.
        val previous = slideAnim
        slideAnim = null
        previous?.cancel()
        finishTravel()
        finishLanding()
        offset = 0f
        pending = 0
        hovered = null
        val oldFan = folderAnim
        folderAnim = null
        oldFan?.cancel()
        folderFrame = null
        folderAmount = 0f
        folder = -1
        menu = -1
        moving = -1
        notice = 0
    }

    // Keep the window expanded until the last frame. Only its content fades,
    // so the handle stays visible and the window can shrink without a flash.
    private fun dismissPanel() {
        if (!expanded || dismissAnim != null) return
        if (!isAttachedToWindow || !isShown || !ValueAnimator.areAnimatorsEnabled()) return reset()
        scene.animate().cancel()
        val content = sheet ?: scene
        val initialAlpha = content.alpha
        val fade = ValueAnimator.ofFloat(0f, 1f)
        dismissAnim = fade
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        removeTargets()
        fade.duration = 170
        fade.interpolator = PathInterpolator(.33f, 0f, .35f, 1f)
        fade.addUpdateListener {
            if (dismissAnim === it) {
                val fraction = it.animatedValue as Float
                content.alpha = initialAlpha * (1f - fraction)
                host.setDismissProgress(fraction)
            }
        }
        fade.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (dismissAnim !== animation) return
                dismissAnim = null
                reset()
            }
        })
        fade.start()
    }

    fun reset() {
        // Lock, banking, interruption and disposal always take effect immediately.
        val fade = dismissAnim
        dismissAnim = null
        fade?.cancel()
        handleMotion.reset()
        val wasExpanded = expanded
        expanded = false
        if (finger?.mode == Mode.HEIGHT) host.position(prefs.left, prefs.height)
        finger = null
        clearModes()
        releaseBack?.invoke()
        releaseBack = null
        routingSheet = false
        sheet?.let {
            removeView(it)
            sheet = null
            hideTab(false) {}
        }
        scene.animate().cancel()
        scene.visibility = VISIBLE
        scene.alpha = 1f
        scene.translationX = 0f
        clearPickup()
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        hits = emptyList()
        removeTargets()
        if (wasExpanded) host.collapse()
        scene.invalidate()
    }

    private fun finishTravel() {
        travel?.cancel()
        travel = null
        progress = 1f
        oldAngles = emptyMap()
    }

    // Move surviving shortcuts along the arc. An intervening gesture settles them immediately.
    private fun animateLayout(before: Map<String, Float>) {
        if (before.isEmpty() || !ValueAnimator.areAnimatorsEnabled()) return
        oldAngles = before
        travel = ValueAnimator.ofFloat(0f,1f).apply {
            duration = 220
            interpolator = ease
            addUpdateListener { progress = it.animatedValue as Float; scene.invalidate() }
            start()
        }
    }

    private fun displayedRoot(index: Int): Spot {
        val target = roots[slots?.position(index) ?: index]
        if (progress >= 1f) return target
        val from = oldAngles[pins[index].id] ?: return target
        return g.point(from + (target.angle - from) * progress)
    }

    private fun previewDestination(drag: DragSlots, target: Int) {
        if (drag.gap == target) return
        // Sample the current frame before changing the destination. Reversing
        // midway through a shift must never snap the neighbors to either end.
        // The lifted pin lands independently. It must never pick up a
        // neighbor's remaining travel time when its own animation ends.
        val before = pins.indices.filter { it != drag.source }
            .associate { pins[it].id to displayedRoot(it).angle }
        finishTravel()
        drag.moveTo(target)
        animateLayout(before)
    }

    private fun finishLanding() {
        val drop = landing ?: return
        landing = null
        drop.animator.cancel()
        scene.invalidate()
    }

    private fun settle(index: Int, carried: Pickup) {
        if (!ValueAnimator.areAnimatorsEnabled()) return
        val drop = Landing(index, carried)
        landing = drop
        drop.animator.apply {
            duration = 150
            interpolator = ease
            addUpdateListener { scene.invalidate() }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (landing === drop) landing = null
                    scene.invalidate()
                }
            })
            start()
        }
    }

    internal fun hideTab(hidden: Boolean, onRetreated: () -> Unit): Boolean =
        handleMotion.setHidden(hidden || sheet != null,
            (!expanded || sheet != null) && isAttachedToWindow && isShown, onRetreated)

    fun dispose() {
        reset()
        handleMotion.setHidden(true, false) {}
    }

    fun refresh() {
        val next = prefs.pins.map(store::entry)
        if (pins != next) {
            if (sheet == null && expanded) {
                val before = pins.zip(roots).associate { (pin, point) -> pin.id to point.angle }
                val changedOrder = prefs.pins != pins.map { it.id }
                finger = null
                clearPickup()
                clearModes()
                pins = next
                rebuild()
                if (changedOrder) animateLayout(before)
            } else pins = next
        }
        scene.invalidate()
    }

    fun back() {
        if (dismissAnim != null) return
        if (expanded && (menu >= 0 || moving >= 0 || folder >= 0 || pickup != null)) {
            val closing = folderFrame
            val amount = folderAmount
            finger = null
            clearPickup()
            clearModes()
            rebuild()
            if (closing != null && amount > 0f) {
                folderFrame = closing
                animateFolder(amount, 0f)
            }
        } else reset()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (dismissAnim != null) return true
        if (expanded && (event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_ESCAPE)) {
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) back()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun removeTargets() {
        while (childCount > 1 && getChildAt(1) !== sheet) removeViewAt(1)
    }

    // Companion controls give keyboard and screen reader users the same targets as the Canvas.
    private fun attachTargets() {
        if (dismissAnim != null) return
        removeTargets()
        for (hit in hits) {
            val half = max(24*d, hit.halfWidth)
            val isHandle = hit.role == Role.HANDLE
            val w = if (isHandle) PanelWindow.HANDLE_WIDTH * d else 2*half
            val h = if (isHandle) PanelWindow.HANDLE_HEIGHT * d else 48*d
            val x = if (isHandle) g.x + g.sign*w/2 else hit.at.x
            val target = View(context).apply {
                isFocusable = true
                contentDescription = hit.label
                setOnClickListener { if (expanded && hit in hits) activate(hit) }
                if (hit.role == Role.HANDLE) setOnLongClickListener { showQuick(); true }
                if (hit.role == Role.APP) setOnLongClickListener { showMenu(hit.index); true }
                setOnFocusChangeListener { _, focused ->
                    setBackgroundColor(if (focused && !isInTouchMode) 0x32ffffff else Color.TRANSPARENT)
                }
            }
            addView(target, LayoutParams(w.roundToInt(), h.roundToInt(), Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = (x - w/2).roundToInt()
                topMargin = (hit.at.y - h/2).roundToInt()
            })
        }
    }

    private fun rebuild(accessible: Boolean = true) {
        if (!expanded || sheet != null) return
        roots = g.roots(pins.size)
        val next = ArrayList<Hit>(16)
        fun action(role: Role, id: Int, x: Float, y: Float, half: Float) {
            next.add(Hit(role, Spot(x,y), string(id), halfWidth = half))
        }
        if (menu >= 0) {
            val hasInfo = pins[menu].children == null && pins[menu].available
            val pitch = if (hasInfo) 54*d else 27*d
            val half = min(g.w/2 - 30*d, 98*d)
            val mid = roots[menu].y.coerceIn(g.t+pitch+25*d, max(g.t+pitch+25*d,g.b-pitch-25*d))
            val center = g.x+g.sign*min(g.w/2, g.radius+half*.74f)
            action(Role.MOVE, R.string.arc_move, center, mid-pitch, half)
            if (hasInfo) action(Role.INFO, R.string.arc_info, center+g.sign*15*d, mid, half)
            action(Role.REMOVE, R.string.arc_remove, center, mid+pitch, half)
        } else {
            next.add(Hit(Role.HANDLE, handle, string(R.string.arc_dismiss)))
            if (pins.isEmpty()) action(Role.ADD, R.string.arc_add, g.middle, g.y, min(116*d, g.w*.41f))
            for ((i, p) in roots.withIndex()) {
                val label = when {
                    folder == i -> string(R.string.arc_close)
                    moving >= 0 -> string(R.string.arc_moved) + " " + pins[i].label
                    else -> pins[i].label
                }
                next.add(Hit(Role.APP, p, label, i))
            }
            if (folder >= 0) {
                val f = fan
                val base = offset.roundToInt()
                for (i in 0 until f.count) {
                    val k = base + i
                    val a = f.start + (k-offset) * f.step
                    next.add(Hit(Role.CHILD, g.point(a, g.outer), folderApps[k].label, k))
                }
                if (offset > .01f)
                    next.add(Hit(Role.EARLIER, g.point(f.start-f.margin, g.outer), string(R.string.arc_prev)))
                if (offset < maxOffset-.01f)
                    next.add(Hit(Role.LATER, g.point(f.last+f.margin, g.outer), string(R.string.arc_next)))
            }
            if (notice != 0 && store.canUndo) {
                val y = if (g.b-g.y > 202*d) g.b-34*d else g.t+33*d
                val x = if (g.h < 420*d) g.middle + g.sign*(g.w/2 - min(140*d, g.w*.44f)) else g.middle
                next.add(Hit(Role.UNDO, Spot(x,y), string(notice) + "    " + string(R.string.arc_undo),
                    halfWidth = min(131*d, g.w*.42f)))
            }
        }
        hits = next
        if (folder >= 0) folderFrame = FolderFrame(folder, folderApps, fan, offset, next)
        if (accessible) attachTargets()
        scene.invalidate()
    }

    private fun band(c: Canvas, radius: Float, start: Float, end: Float, small: Boolean, opacity: Float = 1f) {
        val angle = if (g.left) start else 180 - start
        val sweep = (end-start)*g.sign
        fun paint(color: Int, dp: Float) {
            stroke.color = color
            stroke.alpha = (Color.alpha(color) * opacity).roundToInt()
            stroke.strokeWidth = dp*d
            c.drawArc(g.x-radius,g.y-radius,g.x+radius,g.y+radius,angle,sweep,false,stroke)
        }
        if (prefs.panel) paint(0x6638554b, if (small) 53f else 59f)
        if (prefs.line) paint(0xaafffff8.toInt(), 1.2f)
    }

    private fun label(c: Canvas, p: Spot, name: String, small: Boolean, opacity: Float = 1f) {
        val edge = p.x + g.sign * (if (small) 27 else 31) * d
        val room = (if (g.left) g.r - edge else edge - g.l) - 6*d
        art.label(c, name, edge, p.y, room, !g.left, small, opacity)
    }

    private fun badge(c: Canvas, at: Spot, label: String, half: Float, dark: Boolean,
                      danger: Boolean = false, opacity: Float = 1f) {
        fill.color = if (dark) 0xed24493e.toInt() else 0xfffbf9f1.toInt()
        fill.alpha = (fill.alpha * opacity).roundToInt()
        c.drawRoundRect(at.x-half, at.y-22*d, at.x+half, at.y+22*d, 22*d, 22*d, fill)
        words.color = when {
            dark -> Color.WHITE
            danger -> 0xffa72f28.toInt()
            else -> 0xff214b3a.toInt()
        }
        words.alpha = (255 * opacity).roundToInt()
        val text = TextUtils.ellipsize(label, words, 2*half-20*d, TextUtils.TruncateAt.END).toString()
        c.drawText(text, at.x, at.y-(words.descent()+words.ascent())/2, words)
    }

    private fun drawScene(c: Canvas) {
        if (!expanded) return
        if (roots.isNotEmpty()) {
            val pad = if (roots.size == 1) 12f else 0f
            band(c, g.radius, roots.first().angle-pad, roots.last().angle+pad, false)
        }
        val amount = folderAmount
        for (hit in hits) {
            val p = if (hit.role == Role.APP) displayedRoot(hit.index) else hit.at
            val active = hovered == hit || moving == hit.index && moving >= 0
            when (hit.role) {
                Role.APP -> {
                    if (hit.index == slots?.source || hit.index == landing?.index) continue
                    val size = (if (active) 47 else 42)*d
                    val entry = pins[hit.index]
                    val parent = hit.index == folderFrame?.index
                    val opacity = when {
                        parent -> 1f - amount
                        !entry.available -> .46f
                        else -> 1f - .54f * amount
                    }
                    art.icon(c, entry, p.x, p.y, size, opacity)
                    if (parent && amount > 0f) {
                        val save = c.save()
                        c.rotate(-35f * (1f - amount) * g.sign, p.x, p.y)
                        art.close(c, p.x, p.y, (34f + 8f * amount) * d, prefs.circle, amount)
                        c.restoreToCount(save)
                    }
                    if (prefs.names && amount < 1f && pickup == null)
                        label(c, p, entry.label, false, 1f - amount)
                }
                Role.CHILD, Role.EARLIER, Role.LATER -> Unit // Drawn together with the outer arc.
                Role.HANDLE -> Unit
                else -> {
                    if (hit.role == Role.MOVE) c.drawColor(0x650d211c)
                    badge(c,p,hit.label,hit.halfWidth, hit.role == Role.UNDO, hit.role == Role.REMOVE)
                }
            }
        }
        folderFrame?.let { if (amount > 0f) drawFolder(c, it, amount) }
        landing?.let { drop ->
            val t = drop.animator.animatedValue as? Float ?: 0f
            val start = drop.start
            val end = roots[drop.index]
            art.icon(c, pins[drop.index], start.x + (end.x-start.x)*t, start.y + (end.y-start.y)*t,
                start.diameter + (42*d-start.diameter)*t, 1f)
        }
        if (moving >= 0)
            badge(c, Spot(g.middle,g.t+31*d),string(R.string.arc_move_help),min(138*d,g.w*.45f),true)
    }

    private fun drawFolder(c: Canvas, frame: FolderFrame, amount: Float) {
        if (frame.apps.isEmpty()) {
            badge(c, Spot(g.middle,g.t+31*d),string(R.string.arc_empty),min(138*d,g.w*.45f),
                true, opacity = amount)
            return
        }
        // Grow the whole rail out from the folder. Keep labels upright and measure
        // them at their final positions so their ellipses don't jump during travel.
        val f = frame.fan
        val anchor = roots[frame.index].angle
        val radius = g.outer - (g.outer - g.radius) * .59f * (1f - amount)
        fun spread(angle: Float) = angle + (anchor - angle) * .28f * (1f - amount)
        val pad = if (f.count == 1) 6f else 0f
        band(c, radius, spread(f.start-pad), spread(f.last+pad), true, amount)
        for (hit in frame.controls) {
            if (hit.role != Role.CHILD && hit.role != Role.EARLIER && hit.role != Role.LATER) continue
            val p = if (amount == 1f) hit.at else g.point(spread(hit.at.angle), radius)
            val active = hit == hovered
            if (hit.role == Role.CHILD) {
                val k = hit.index - frame.offset
                val fade = (1 - 2 * max(0f, max(-k, k-f.count+1))).coerceIn(0f,1f)
                val app = frame.apps[hit.index]
                val size = (if (active) 45 else 39)*d * (.72f + .28f*amount)
                art.icon(c, app, p.x, p.y, size, fade * amount)
                if (prefs.names && fade > 0f && amount > .35f) {
                    val save = c.save()
                    c.translate(p.x-hit.at.x, p.y-hit.at.y)
                    label(c, hit.at, app.label, true, fade * ((amount-.35f)/.65f))
                    c.restoreToCount(save)
                }
            } else {
                val up = hit.role == Role.EARLIER
                val angle = if (up) (p.angle + f.margin/2)*g.sign+180 else (p.angle-f.margin/2)*g.sign
                art.tip(c, p.x, p.y, angle, active, amount)
            }
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        // The handle responds to touch independently of the sliding arc.
        if (expanded) handleMotion.draw(canvas, g.x, g.y, g.sign)
        else handleMotion.draw(canvas, if (prefs.left) 0f else width.toFloat(),
            height/2f, if (prefs.left) 1f else -1f)
        super.dispatchDraw(canvas)
        val carried = pickup ?: return
        val app = pins.getOrNull(finger?.hit?.index ?: -1) ?: return
        if (carried.armed) {
            canvas.drawColor(0x660d211c)
            badge(canvas, Spot(g.middle,(g.t+g.b)/2),string(R.string.arc_remove_prompt),
                min(130*d,g.w*.44f),false,true)
        }
        art.bin(canvas,g.bin.x,g.bin.y,lid)
        art.icon(canvas,app,carried.x,carried.y,carried.diameter,1f)
    }

    private fun clearPickup() {
        slots = null
        pickup = null
        lidAnim?.cancel()
        lidAnim = null
        lid = 0f
        scene.setRenderEffect(null)
        scene.invalidate()
        invalidate()
    }

    private fun drag(f: Finger) {
        val p = f.current
        val armed = pickup?.armed == true
        val drag = slots ?: return
        val nearest = roots.minByOrNull { it.distance(p.x, p.y) }
        val next = g.magnet(p.x,p.y,armed,nearest)
        pickup = next
        hovered = null
        previewDestination(drag, if (next.armed) drag.source else drag.destination(g, roots, p))
        if (armed != next.armed) {
            if (next.armed) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            scene.setRenderEffect(if (next.armed)
                RenderEffect.createBlurEffect(6*d,6*d,Shader.TileMode.CLAMP) else null)
            lidAnim?.cancel()
            lidAnim = ValueAnimator.ofFloat(lid, if (next.armed) 1f else 0f).apply {
                duration = 130
                addUpdateListener { lid = it.animatedValue as Float; invalidate() }
                start()
            }
        }
        scene.invalidate()
        invalidate()
    }

    private fun hitAt(pos: Spot): Hit? {
        var best: Hit? = null
        var distance = Float.MAX_VALUE
        for (hit in hits) {
            if (hit.halfWidth > 0) {
                if (abs(pos.x-hit.at.x) < hit.halfWidth && abs(pos.y-hit.at.y) <= 24*d) return hit
                continue
            }
            if (hit.role == Role.HANDLE) {
                if (abs(pos.x-g.x) <= PanelWindow.HANDLE_WIDTH*d &&
                    abs(pos.y-g.y) <= PanelWindow.HANDLE_HEIGHT*d/2) return hit
                continue
            }
            val gap = hit.at.distance(pos.x, pos.y)
            val reach = if (hit.role == Role.EARLIER || hit.role == Role.LATER) 30*d else 26*d
            if (gap < distance && gap <= reach) {
                best = hit
                distance = gap
            }
        }
        return best
    }

    private fun onOuterRail(p: Spot): Boolean {
        if (folder < 0) return false
        val f = fan
        val angle = Math.toDegrees(atan2((p.y-g.y).toDouble(), ((p.x-g.x)*g.sign).toDouble())).toFloat()
        return abs(hypot(p.x-g.x,p.y-g.y)-g.outer) <= 39*d &&
            angle in f.start-f.margin-8..f.last+f.margin+8
    }

    private fun showMenu(index: Int) {
        clearModes()
        menu = index
        rebuild()
    }

    private fun openFolder(index: Int) {
        val previous = folderFrame?.takeIf { it.index == index }
        val from = if (previous == null) 0f else folderAmount
        clearModes()
        folder = index
        if (previous != null) {
            offset = previous.offset.roundToInt().coerceIn(0, maxOffset).toFloat()
            pending = offset.toInt()
        }
        rebuild()
        animateFolder(from, 1f)
    }

    private fun animateFolder(from: Float, to: Float) {
        if (from == to || !ValueAnimator.areAnimatorsEnabled()) {
            folderAmount = to
            if (to == 0f) folderFrame = null
            scene.invalidate()
            return
        }
        folderAmount = from
        val anim = ValueAnimator.ofFloat(from, to)
        folderAnim = anim
        anim.duration = ((if (to > from) 360 else 280) * abs(to-from)).toLong().coerceAtLeast(80L)
        anim.interpolator = entrance
        anim.addUpdateListener {
            folderAmount = it.animatedValue as Float
            scene.invalidate()
        }
        anim.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (folderAnim !== animation) return
                folderAnim = null
                folderAmount = to
                if (to == 0f) folderFrame = null
                scene.invalidate()
            }
        })
        anim.start()
    }

    private fun edit(index: Int, target: Int?) {
        clearModes()
        if (target == null) store.remove(index) else store.move(index,target)
        if (target != index) showUndo(target == null)
        rebuild()
    }

    private fun showUndo(removed: Boolean) {
        if (!store.canUndo) return
        notice = if (removed) R.string.arc_removed else R.string.arc_updated
        postDelayed(clearNotice,4200)
    }

    private fun dropShortcut() {
        val drag = slots ?: return
        val carried = pickup ?: return
        clearPickup()
        if (carried.armed) {
            edit(drag.source, null)
            return
        }
        if (drag.gap != drag.source) {
            // Match the preview before the synchronous store notification. The
            // existing shift animation is keyed by pin ID and can run to its end.
            pins = pins.indices.sortedBy { drag.position(it) }.map { pins[it] }
            store.move(drag.source, drag.gap)
            showUndo(false)
        }
        rebuild()
        settle(drag.gap, carried)
    }

    private fun launch(entry: Entry) {
        reset()
        host.launch(entry)
    }

    private fun activate(hit: Hit?) {
        when (hit?.role) {
            null, Role.HANDLE -> dismissPanel()
            Role.ADD -> { reset(); host.openManager() }
            Role.APP -> {
                val index = hit.index
                val pin = pins[index]
                when {
                    moving >= 0 -> edit(moving,index)
                    index == folder -> back()
                    pin.children != null -> openFolder(index)
                    !pin.available -> showMenu(index)
                    else -> launch(pin)
                }
            }
            Role.CHILD -> folderApps.getOrNull(hit.index)?.let(::launch)
            Role.EARLIER -> scrollToIndex(pending-1)
            Role.LATER -> scrollToIndex(pending+1)
            Role.MOVE -> { moving = menu; menu = -1; rebuild() }
            Role.INFO -> {
                val app = pins[menu]
                reset()
                host.info(app)
            }
            Role.REMOVE -> edit(menu,null)
            Role.UNDO -> { clearModes(); store.undo(); rebuild() }
        }
    }

    private fun scrollToIndex(index: Int) {
        slideAnim?.cancel()
        pending = index.coerceIn(0,maxOffset)
        val dest = pending.toFloat()
        if (abs(dest-offset) < .001f || !ValueAnimator.areAnimatorsEnabled()) {
            offset = dest
            rebuild()
            return
        }
        slideAnim = ValueAnimator.ofFloat(offset,dest).apply {
            duration = 210
            interpolator = ease
            addUpdateListener { offset = it.animatedValue as Float; rebuild(false) }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (animation == slideAnim) {
                        slideAnim = null
                        rebuild()
                    }
                }
            })
        }
        slideAnim?.start()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (dismissAnim != null) return true
        val a = event.actionMasked
        if (a == MotionEvent.ACTION_DOWN) {
            routingSheet = sheet?.let { event.x >= it.left && event.x < it.right &&
                event.y >= it.top && event.y < it.bottom } == true
        }
        if (routingSheet) {
            super.dispatchTouchEvent(event)
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) routingSheet = false
            return true
        }
        // Preserve physical coordinates even on the frames before Android relays out the window.
        val point = Spot(event.rawX,event.rawY)
        when (a) {
            MotionEvent.ACTION_DOWN -> begin(point,event)
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> cancelFinger()
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                val f = finger ?: return true
                if (event.getPointerId(0) != f.id) { cancelFinger(); return true }
                update(f,point,event.eventTime)
                if (a == MotionEvent.ACTION_UP && finger === f) finish(f,event.eventTime)
            }
        }
        return true
    }

    private fun begin(p: Spot, event: MotionEvent) {
        if (finger != null) cancelFinger()
        if (travel != null) finishTravel()
        finishLanding()
        if (!expanded) measureScreen()
        val hit = if (expanded && sheet == null) hitAt(p) else null
        val mode = when {
            !expanded -> Mode.EDGE
            sheet != null -> Mode.PRESS
            folder >= 0 && (hit?.role in listOf(Role.EARLIER,Role.LATER,Role.CHILD) ||
                (hit == null && onOuterRail(p))) -> Mode.SLIDE
            else -> Mode.PRESS
        }
        val f = Finger(event.getPointerId(0),p,hit,mode)
        finger = f
        hovered = hit
        if (mode == Mode.EDGE || hit?.role == Role.HANDLE) handleMotion.press(holdTime)
        if (mode == Mode.SLIDE) {
            if (hit?.role != Role.LATER && hit?.role != Role.EARLIER && slideAnim != null) {
                f.stopping = true
                slideAnim?.cancel()
            }
            f.slide = Slide(offset,d,slop,maxOffset,event.eventTime)
        }
        if (mode == Mode.EDGE || hit?.role == Role.HANDLE ||
            (hit?.role == Role.APP && folder < 0 && moving < 0)) postDelayed(hold, holdTime)
        scene.invalidate()
    }

    private fun longPress() {
        val f = finger ?: return
        val hit = if (f.mode == Mode.SWEEP) hovered else f.hit
        if (f.mode == Mode.EDGE || hit?.role == Role.HANDLE) {
            f.mode = Mode.WAIT
            showQuick()
            haptics.hold(this)
        } else if (hit?.role == Role.APP && folder < 0) {
            if (pins[hit.index].children != null) {
                haptics.hold(this)
                f.mode = Mode.SWEEP
                openFolder(hit.index)
            } else if (f.mode == Mode.PRESS) {
                haptics.hold(this)
                f.mode = Mode.WAIT
                showMenu(hit.index)
            }
        }
    }

    private fun update(f: Finger, p: Spot, time: Long) {
        f.current = p
        val dx = p.x-f.origin.x
        val dy = p.y-f.origin.y
        if (f.mode == Mode.EDGE || f.mode == Mode.HEIGHT || f.mode == Mode.SWEEP ||
            f.hit?.role == Role.HANDLE) handleMotion.drag(dx * g.sign / d)
        // A thumb resting on the narrow handle can drift a few dp. Keep the
        // original swipe threshold and respect the system long-press duration.
        val tolerance = when {
            f.mode == Mode.EDGE || f.hit?.role == Role.HANDLE -> max(slop, 12*d)
            f.hit?.role == Role.APP -> max(slop, 10*d)
            else -> slop
        }
        if (!f.moved && hypot(dx,dy) > tolerance) {
            f.moved = true
            if (f.mode != Mode.SWEEP) removeCallbacks(hold)
        }
        if (f.mode == Mode.EDGE && f.moved) {
            if (abs(dy) > 1.25f*abs(dx)) f.mode = Mode.HEIGHT
            else if (prefs.swipe && dx*g.sign >= 13*d) {
                f.mode = Mode.SWEEP
                open()
            }
        }
        // The same finger can keep moving after a hold opens the menu or folder.
        // A sweep that originated on the handle still selects folder contents.
        if (f.moved && f.hit?.role == Role.APP && moving < 0 &&
            ((f.mode == Mode.PRESS && folder < 0) ||
                (f.mode == Mode.WAIT && menu == f.hit.index) ||
                (f.mode == Mode.SWEEP && folder == f.hit.index))) {
            if (f.mode == Mode.PRESS) {
                performHapticFeedback(if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.DRAG_START
                    else HapticFeedbackConstants.GESTURE_START)
            }
            clearModes()
            f.mode = Mode.PULL
            slots = DragSlots(f.hit.index)
            removeTargets()
            rebuild(false)
        }
        when (f.mode) {
            Mode.HEIGHT -> {
                yFraction = ((initialHeight+dy)/displayHeight).coerceIn(.38f,.66f)
                host.position(prefs.left,yFraction)
            }
            Mode.SWEEP -> {
                val hit = hitAt(p)?.takeIf {
                    if (folder >= 0) it.role == Role.CHILD else it.role == Role.APP
                }
                if (hit != null) f.aimed = true
                if (hovered != hit) {
                    removeCallbacks(hold)
                    hovered = hit
                    if (hit != null) {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        if (hit.role == Role.APP && folder < 0 && pins[hit.index].children != null)
                            postDelayed(hold, holdTime)
                    }
                    scene.invalidate()
                }
            }
            Mode.PULL -> drag(f)
            Mode.SLIDE -> {
                val slide = f.slide ?: return
                slide.update(dx,dy,time)
                if (slide.moved) {
                    slideAnim?.cancel()
                    hovered = null
                    offset = slide.position
                    rebuild(false)
                }
            }
            else -> Unit
        }
    }

    private fun finish(f: Finger,time: Long) {
        handleMotion.release()
        finger = null
        removeCallbacks(hold)
        val target = hovered
        hovered = null
        scene.invalidate()
        when (f.mode) {
            Mode.EDGE -> if (!f.moved && !prefs.swipe) open()
            Mode.HEIGHT -> store.update { it.copy(height = yFraction) }
            Mode.SWEEP -> {
                if (target != null) activate(target)
                else if (abs(f.current.x-g.x) < PanelWindow.HANDLE_WIDTH*.5f*d || (f.aimed && folder < 0)) reset()
            }
            Mode.PRESS -> if (!f.moved && (f.hit?.role != Role.HANDLE || !prefs.swipe)) activate(f.hit)
            Mode.PULL -> dropShortcut()
            Mode.SLIDE -> {
                val slide = f.slide ?: return
                if (slide.moved || f.stopping) scrollToIndex(slide.target(time))
                else if (f.hit != null) activate(f.hit)
                else if (folder >= 0) {
                    val f1 = fan
                    val angle = Math.toDegrees(atan2((f.origin.y-g.y).toDouble(), ((f.origin.x-g.x)*g.sign).toDouble())).toFloat()
                    // An extra rapid tap on a disappearing triangle is harmless.
                    if (angle in f1.start..f1.last) dismissPanel()
                }
            }
            Mode.WAIT -> Unit
        }
    }

    private fun cancelFinger() {
        if (finger != null) reset()
    }
}

