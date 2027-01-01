package com.jisrstudio.edgearc

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.function.Consumer
import kotlin.math.roundToInt

internal object Ui {
    const val match = -1
    const val wrap = -2
    val paper = 0xfff3f0e7.toInt()
    val card = 0xfffcfaf4.toInt()
    val ink = 0xff293c34.toInt()
    val dim = 0xff566052.toInt()
    val teal = 0xff2c5141.toInt()
    val sage = 0xffd4ded3.toInt()
    val mint = 0xffe0e9df.toInt()
    val line = 0x52a2ac9d
    val red = 0xffa6392b.toInt()
    val rose = 0xfff9e8e2.toInt()
}

internal fun Context.dp(value: Int) = (resources.displayMetrics.density * value).roundToInt()

internal fun Context.surface(color: Int, radius: Int = 18) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(radius).toFloat()
}

internal fun View.action(color: Int = 0, radius: Int = 12, click: () -> Unit) {
    background = RippleDrawable(ColorStateList.valueOf(0x22376351),
        context.surface(color, radius), context.surface(-1, radius))
    isFocusable = true
    setOnClickListener { click() }
}

internal fun Context.caption(
    stringId: Int = 0,
    size: Int = 15,
    color: Int = Ui.ink,
    bold: Boolean = false
) = TextView(this).apply {
    if (stringId != 0) setText(stringId)
    setTextColor(color)
    textSize = size.toFloat()
    gravity = Gravity.CENTER_VERTICAL or Gravity.START
    if (bold) typeface = android.graphics.Typeface.create("sans-serif-medium", 0)
}

internal fun Context.button(id: Int, solid: Boolean = false, click: () -> Unit) =
    caption(id, 16, if (solid) Ui.card else Ui.teal, true).apply {
        gravity = Gravity.CENTER
        minHeight = dp(48)
        setPadding(dp(10), dp(8), dp(10), dp(8))
        action(if (solid) Ui.teal else 0, 26, click)
        accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = "android.widget.Button"
            }
        }
    }

internal fun Context.row() = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
}

internal fun Context.column() = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
}

internal fun LinearLayout.fill(view: View) =
    addView(view, LinearLayout.LayoutParams(0, Ui.wrap, 1f))

internal fun LinearLayout.divider() {
    val inset = context.dp(14)
    addView(View(context).apply { setBackgroundColor(Ui.line) },
        LinearLayout.LayoutParams(Ui.match, 1).apply { setMargins(inset, 0, inset, 0) })
}

internal fun View.bindStore(store: Store, render: () -> Unit) {
    addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {
            store.observe(render)
            render()
        }
        override fun onViewDetachedFromWindow(v: View) {
            store.unobserve(render)
        }
    })
    if (isAttachedToWindow) store.observe(render)
    render()
}

private fun Context.cat(side: Int) = ImageView(this).apply {
    setImageResource(R.drawable.cat)
    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    layoutParams = LinearLayout.LayoutParams(dp(side), dp(side), 0f).apply {
        gravity = Gravity.CENTER
    }
}

private fun Context.brand() = caption(size = 28, bold = true).apply {
    setText(R.string.app_name)
    isAccessibilityHeading = true
    setPaddingRelative(dp(10), 0, 0, 0)
}

// Draw the same compact switch in the overlay and activity, independent of OEM themes.
private class Thumb(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var active = false
    private var twoOptions = false
    private var fraction = 0f
    private var animator: android.animation.ValueAnimator? = null

    fun select(value: Boolean, either: Boolean) {
        val changed = active != value
        active = value
        twoOptions = either
        val end = if (value) 1f else 0f
        if (changed && isLaidOut) {
            animator?.cancel()
            animator = android.animation.ValueAnimator.ofFloat(fraction, end).apply {
                duration = 150
                addUpdateListener {
                    fraction = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        } else if (!isLaidOut) {
            fraction = end
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        paint.color = when {
            active -> Ui.teal
            twoOptions -> 0xff647f70.toInt()
            else -> 0xff909b90.toInt()
        }
        val r = height * .5f
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, paint)
        paint.color = -1
        val x = if (layoutDirection == LAYOUT_DIRECTION_RTL) 1f - fraction else fraction
        canvas.drawCircle(r + x * (width - height), r, r * .77f, paint)
    }
}

private class Setting(
    context: Context,
    stringId: Int,
    store: Store,
    private val read: (Prefs) -> Boolean,
    onLabel: Int = 0,
    offLabel: Int = 0,
    change: () -> Unit
) : LinearLayout(context) {
    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = context.dp(51)
        val side = context.dp(15)
        setPaddingRelative(side, context.dp(8), side, context.dp(8))
        val value = context.caption(size = 14, color = Ui.teal, bold = true)
        val thumb = Thumb(context)
        // Physical handle edges stay fixed even when the text direction changes.
        if (stringId == R.string.ui_side) thumb.layoutDirection = LAYOUT_DIRECTION_LTR
        fill(context.caption(stringId))
        if (onLabel != 0) {
            value.maxWidth = context.dp(100)
            value.setPaddingRelative(context.dp(4), 0, context.dp(9), 0)
            addView(value)
        }
        addView(thumb, context.dp(44), context.dp(28))
        contentDescription = context.getString(stringId)
        action(click = change)
        bindStore(store) {
            val checked = read(store.prefs)
            thumb.select(checked, onLabel != 0)
            isSelected = checked
            if (onLabel != 0) {
                val current = context.getString(if (checked) onLabel else offLabel)
                if (value.text != current) value.text = current
                stateDescription = current
            }
        }
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.Switch"
        info.isCheckable = true
        info.isChecked = isSelected
        info.isSelected = false
    }
}

private fun LinearLayout.controls(store: Store) {
    addView(Setting(context, R.string.ui_open, store, { it.swipe },
        R.string.ui_swipe, R.string.ui_tap) {
        store.update { it.copy(swipe = !it.swipe) }
    })
    divider()
    addView(Setting(context, R.string.ui_close, store, { it.circle },
        R.string.ui_circle, R.string.ui_square) {
        store.update { it.copy(circle = !it.circle) }
    })
    divider()
    addView(Setting(context, R.string.ui_side, store, { !it.left },
        R.string.ui_right, R.string.ui_left) {
        store.update { it.copy(left = !it.left) }
    })
}

private fun LinearLayout.appearance(store: Store) {
    addView(Setting(context, R.string.ui_panel, store, { it.panel }) {
        store.update { it.copy(panel = !it.panel) }
    })
    divider()
    addView(Setting(context, R.string.ui_line, store, { it.line }) {
        store.update { it.copy(line = !it.line) }
    })
    divider()
    addView(Setting(context, R.string.ui_names, store, { it.names }) {
        store.update { it.copy(names = !it.names) }
    })
}

private fun Context.manage(store: Store, count: Boolean, click: () -> Unit) = row().apply {
    action(click = click)
    minimumHeight = dp(54)
    setPadding(dp(15), dp(8), dp(15), dp(8))
    fill(caption(R.string.ui_manage, bold = true))
    if (count) {
        val value = caption(size = 13, color = Ui.dim).apply { maxWidth = dp(120) }
        addView(value)
        bindStore(store) {
            value.text = getString(R.string.ui_count, store.prefs.pins.size, PinOrder.LIMIT)
        }
    }
    addView(caption(size = 25, color = Ui.teal).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        text = if (resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL) "‹" else "›"
        setPaddingRelative(dp(10), 0, 0, 0)
    })
}

fun quickPanel(context: Context, store: Store, onManage: () -> Unit): View = with(context) {
    ScrollView(this).apply {
        background = surface(Ui.card, 25)
        clipToOutline = true
        isVerticalScrollBarEnabled = false
        isClickable = true
        accessibilityPaneTitle = getString(R.string.ui_quick)
        val content = column().apply {
            setPadding(dp(3), dp(12), dp(3), dp(6))
            addView(cat(33))
            addView(View(context), Ui.match, dp(8))
            divider()
            addView(manage(store, false, onManage))
            divider()
            controls(store)
            divider()
            appearance(store)
        }
        addView(content, Ui.match, Ui.wrap)
    }
}

private fun LinearLayout.section(title: Int, content: LinearLayout.() -> Unit) {
    if (title != 0) {
        addView(context.caption(title, 14, Ui.dim, true).apply {
            isAccessibilityHeading = true
            setPadding(context.dp(10), context.dp(21), context.dp(10), context.dp(8))
        })
    }
    addView(context.column().apply {
        background = context.surface(Ui.card)
        clipToOutline = true
        content()
    })
}

private fun Context.page(contents: LinearLayout.() -> Unit) = ScrollView(this).apply {
    isFillViewport = true
    addView(column().apply {
        val inset = dp(19)
        setPadding(inset, dp(12), inset, dp(24))
        contents()
    }, Ui.match, Ui.wrap)
}

internal fun settingsPage(
    context: Context,
    store: Store,
    enable: () -> Unit,
    onManage: () -> Unit,
    done: () -> Unit,
    battery: () -> Unit = {},
    usage: () -> Unit = {},
    addTile: () -> Unit = {},
    notificationSettings: () -> Unit = {},
    overlaySettings: () -> Unit = {}
): View = context.page {
    addView(context.row().apply {
        setPaddingRelative(context.dp(3), 0, 0, context.dp(12))
        addView(context.cat(36))
        fill(context.brand())
        addView(context.button(R.string.ui_done, click = done))
    })
    section(0) {
        addView(Setting(context, R.string.ui_enable, store, { it.enabled }, change = enable))
        divider()
        addView(context.manage(store, true, onManage))
        addView(context.column().apply {
            divider()
            addView(context.button(R.string.tile_add, click = addTile).apply {
                val icon = context.getDrawable(R.drawable.ic_tile)?.mutate()
                icon?.setTint(Ui.teal)
                setCompoundDrawablesRelativeWithIntrinsicBounds(icon, null, null, null)
                compoundDrawablePadding = context.dp(8)
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setPaddingRelative(context.dp(15), context.dp(8), context.dp(15), context.dp(8))
            }, Ui.match, Ui.wrap)
            TilePlacement.watch(this)
        })
    }
    section(R.string.ui_controls) {
        controls(store)
    }
    section(R.string.ui_appearance) {
        // Keep the preview beside the switches unless the labels need the full width.
        val config = resources.configuration
        val inline = config.screenWidthDp >= 340 && config.fontScale <= 1.3f
        val inset = context.dp(12)
        val previewView = ArcPreview(context, store, false, compact = inline)
        val preview = FrameLayout(context).apply {
            addView(previewView, Ui.match, Ui.match)
            val add = context.button(R.string.ui_add, true, onManage)
            addView(add, FrameLayout.LayoutParams(Ui.wrap, Ui.wrap, Gravity.CENTER))
            bindStore(store) {
                add.visibility = if (store.prefs.pins.isEmpty()) View.VISIBLE else View.GONE
            }
        }
        if (inline) {
            addView(context.row().apply {
                setPaddingRelative(0, context.dp(7), inset, context.dp(7))
                fill(context.column().apply { appearance(store) })
                addView(preview, context.dp(110), context.dp(138))
            }, Ui.match, Ui.wrap)
        } else {
            appearance(store)
            addView(preview, LinearLayout.LayoutParams(Ui.match, context.dp(216)).apply {
                setMargins(inset, context.dp(6), inset, inset)
            })
        }
        divider()
        addView(Setting(context, R.string.blur_method, store, { it.windowBlur },
            R.string.blur_window, R.string.blur_screen) {
            store.update { it.copy(windowBlur = !it.windowBlur) }
        })
        divider()
        addView(BlurControl(context, store, previewView), Ui.match, Ui.wrap)
        addView(context.hintText().apply {
            setText(R.string.ui_blur_unavailable)
            val manager = requireNotNull(context.getSystemService(WindowManager::class.java))
            val update = Consumer<Boolean> { enabled ->
                visibility = if (enabled || store.prefs.blurPercent == 0) View.GONE else View.VISIBLE
            }
            bindStore(store) { update.accept(manager.isCrossWindowBlurEnabled) }
            addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    manager.addCrossWindowBlurEnabledListener(context.mainExecutor, update)
                }
                override fun onViewDetachedFromWindow(v: View) {
                    manager.removeCrossWindowBlurEnabledListener(update)
                }
            })
        })
    }
    section(R.string.ui_system) {
        addView(Setting(context, R.string.ui_restart, store, { it.startAfterRestart }) {
            store.update { it.copy(startAfterRestart = !it.startAfterRestart) }
        })
        divider()
        addView(context.row().apply {
            minimumHeight = context.dp(51)
            setPadding(context.dp(15), context.dp(8), context.dp(15), context.dp(8))
            action(click = battery)
            fill(context.caption(R.string.ui_battery))
            val status = context.caption(size = 13, color = Ui.teal, bold = true)
            status.maxWidth = context.dp(126)
            addView(status)
            bindStore(store) { status.setText(context.batteryStatus()) }
            addView(context.caption(size = 23, color = Ui.teal).apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                text = if (resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL) "‹" else "›"
                setPaddingRelative(context.dp(8), 0, 0, 0)
            })
        })
        addView(context.hintText().apply { setText(R.string.ui_battery_help) })
        addView(HandleNoticeSettings(context, notificationSettings))
    }
    section(R.string.ui_privacy) {
        addView(Setting(context, R.string.ui_bank, store, { it.hideBanking }) {
            store.update { it.copy(hideBanking = !it.hideBanking) }
            if (store.prefs.hideBanking && !context.hasUsageAccess()) usage()
        })
        val help = context.hintText()
        addView(help)
        val grant = context.button(R.string.ui_usage_grant, click = usage)
        addView(grant, Ui.match, Ui.wrap)
        divider()
        addView(context.button(R.string.ui_overlay_review, click = overlaySettings), Ui.match, Ui.wrap)
        addView(context.hintText().apply { setText(R.string.ui_bank_help) })
        bindStore(store) {
            val enabled = store.prefs.hideBanking
            val access = enabled && context.hasUsageAccess()
            help.setText(when {
                !enabled -> R.string.ui_usage_disabled
                access -> R.string.ui_usage_active
                else -> R.string.ui_usage_help
            })
            grant.visibility = if (enabled && !access) View.VISIBLE else View.GONE
        }
    }
}

private fun Context.hintText() = caption(size = 13, color = Ui.dim).apply {
    setPadding(dp(15), 0, dp(15), dp(13))
}

internal fun welcomePage(
    context: Context, store: Store, enable: () -> Unit, defer: () -> Unit
): View = context.page {
    gravity = Gravity.CENTER_VERTICAL
    addView(context.row().apply {
        gravity = Gravity.CENTER
        setPadding(0, context.dp(12), 0, context.dp(20))
        addView(context.cat(44))
        addView(context.brand())
    })
    addView(ArcPreview(context, store, true), Ui.match, context.dp(242))
    val inset = context.dp(18)
    addView(context.column().apply {
        setPadding(0, inset, 0, inset)
        val hints = listOf(R.string.ui_hint_swipe, R.string.ui_hint_close, R.string.ui_hint_hold)
        hints.forEachIndexed { i, hint ->
            addView(context.row().apply {
                minimumHeight = context.dp(47)
                setPadding(context.dp(6), context.dp(6), 0, context.dp(6))
                val side = context.dp(29)
                addView(context.caption(size = 14, color = Ui.teal, bold = true).apply {
                    text = (i + 1).toString()
                    gravity = Gravity.CENTER
                    background = context.surface(Ui.sage, 18)
                }, side, side)
                fill(context.caption(hint, 16).apply {
                    setPaddingRelative(context.dp(12), 0, 0, 0)
                })
            })
        }
    })
    addView(context.button(R.string.ui_enable, true, enable))
    addView(context.button(R.string.ui_later, click = defer))
}

