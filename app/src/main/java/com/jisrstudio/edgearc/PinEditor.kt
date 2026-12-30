package com.jisrstudio.edgearc

import android.app.AlertDialog
import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView

/** Also handles physical keyboards, where a focused field may have no IME window. */
internal fun EditText.trackEditing(store: Store) {
    val token = Any()
    setOnFocusChangeListener { v, focused -> store.editing(token, focused && v.isAttachedToWindow) }
    addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) = store.editing(token, v.hasFocus())
        override fun onViewDetachedFromWindow(v: View) = store.editing(token, false)
    })
}

/** Changes commit individually. Filling an occupied slot requires a second, explicit tap. */
internal class PinEditor(
    context: Context,
    private val store: Store,
    initialQuery: String,
    private val done: () -> Unit
) : LinearLayout(context) {
    private val search = EditText(context)
    private val list = ListView(context)
    private val pins = context.row()
    private val title = context.caption(size = 15, bold = true)
    private val hint = context.caption(size = 14, color = Ui.dim)
    private val empty = context.caption(R.string.ui_empty, 15, Ui.dim)
    private val undo = context.button(R.string.ui_undo) {
        pending = null
        store.undo()
    }
    private val cancel = context.button(R.string.ui_cancel) { cancelReplacement() }
    private val rows = Choices()
    private var folderDialog: AlertDialog? = null
    private var pending: String? = null
    val query: String get() = search.text.toString()

    init {
        val gutter = context.dp(16)
        orientation = VERTICAL
        setPadding(gutter, context.dp(8), gutter, 0)
        accessibilityPaneTitle = context.getString(R.string.ui_manage)
        isFocusableInTouchMode = true
        requestFocus()
        addView(context.row().apply {
            setPadding(0, 0, 0, context.dp(6))
            fill(context.caption(R.string.ui_manage, 22, bold = true).apply {
                isAccessibilityHeading = true
            })
            addView(undo)
            addView(context.button(R.string.ui_done, click = done))
        })
        addView(search.apply {
            trackEditing(store)
            setHint(R.string.ui_search)
            setTextColor(Ui.ink)
            setHintTextColor(Ui.dim)
            textSize = 16f
            background = context.surface(Ui.card, 24)
            setPadding(gutter, context.dp(8), gutter, context.dp(8))
            minHeight = context.dp(48)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setSingleLine()
            imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setText(initialQuery)
            setSelection(initialQuery.length)
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_SEARCH) hideKeyboard()
                action == EditorInfo.IME_ACTION_SEARCH
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(text: Editable?) {
                    if (pending != null) cancelReplacement() else filter()
                    list.setSelection(0)
                }
            })
        })
        val header = context.column().apply {
            val inner = context.dp(12)
            setPadding(0, inner, 0, context.dp(8))
            addView(context.column().apply {
                background = context.surface(Ui.card)
                setPadding(inner, 0, inner, inner)
                addView(context.row().apply {
                    minimumHeight = context.dp(44)
                    title.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                    fill(title)
                    addView(cancel)
                })
                addView(HorizontalScrollView(context).apply {
                    isFillViewport = true
                    isHorizontalScrollBarEnabled = true
                    pins.gravity = Gravity.CENTER
                    addView(pins, Ui.wrap, Ui.wrap)
                })
                hint.setPadding(0, context.dp(8), 0, 0)
                addView(hint)
            })
            addView(context.row().apply {
                setPaddingRelative(context.dp(10), context.dp(6), 0, 0)
                fill(context.caption(R.string.ui_folders, 15, Ui.dim, true).apply {
                    isAccessibilityHeading = true
                })
                addView(context.button(R.string.folder_new) { editFolder(null) })
            })
            addView(empty.apply {
                gravity = Gravity.CENTER
                setPadding(0, gutter, 0, gutter)
            })
        }
        list.apply {
            addHeaderView(header, null, false)
            itemsCanFocus = true
            divider = ColorDrawable(Ui.line)
            dividerHeight = 1
            setHeaderDividersEnabled(false)
            adapter = rows
            setOnItemClickListener { _, _, position, _ ->
                val item = rows.items.getOrNull(position - headerViewsCount)
                if (item != null) choose(item.id)
            }
        }
        addView(list, LayoutParams(Ui.match, 0, 1f))
        bindStore(store) { render() }
    }

    override fun onDetachedFromWindow() {
        folderDialog?.dismiss()
        folderDialog = null
        super.onDetachedFromWindow()
    }

    private fun editFolder(id: String?) {
        if (folderDialog?.isShowing == true) return
        hideKeyboard()
        cancelReplacement()
        folderDialog = showFolderEditor(context, store, id) { saved ->
            search.text.clear()
            // A new folder uses a free slot, or asks which slot to replace.
            // Renaming a folder never changes its existing pin state.
            if (id == null) choose(saved)
            list.setSelection(0)
        }
    }

    private fun hideKeyboard() {
        context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(windowToken, 0)
        search.clearFocus()
    }

    fun cancelReplacement(): Boolean {
        if (pending == null) return false
        pending = null
        render()
        return true
    }

    private fun choose(id: String) {
        val current = store.prefs.pins
        if (id in current) {
            editSlot(id)
        } else if (pending == id) {
            cancelReplacement()
        } else if (current.size < PinOrder.LIMIT) {
            pending = null
            store.setPins(current + id)
        } else {
            pending = id
            hideKeyboard()
            render()
            list.setSelection(0)
        }
    }

    private fun editSlot(id: String) {
        val current = store.prefs.pins
        val index = current.indexOf(id)
        if (index < 0) return
        val replacement = pending
        pending = null
        if (replacement == null) store.remove(index)
        else if (replacement !in current && store.entry(replacement).available) {
            store.setPins(current.toMutableList().apply { set(index, replacement) })
        } else render()
    }

    private fun render() {
        val current = store.prefs.pins
        if (current.size != PinOrder.LIMIT || pending?.let {
                it in current || !store.entry(it).available
            } == true) pending = null
        val replacement = pending?.let(store::entry)
        title.text = if (replacement == null)
            context.getString(R.string.ui_count, current.size, PinOrder.LIMIT)
        else context.getString(R.string.ui_replace_with, replacement.label)
        cancel.visibility = if (replacement == null) GONE else VISIBLE
        undo.visibility = if (store.canUndo && replacement == null) VISIBLE else GONE
        hint.setText(R.string.ui_pick)
        hint.visibility = if (replacement == null) GONE else VISIBLE
        pins.removeAllViews()
        val side = context.dp(48)
        repeat(PinOrder.LIMIT) { index ->
            val item = current.getOrNull(index)?.let(store::entry)
            val tile = FrameLayout(context)
            val icon = ImageView(context)
            val iconSize = context.dp(36)
            tile.addView(icon, FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER))
            if (item == null) {
                icon.background = context.surface(Ui.mint, 11)
            } else {
                icon.bindIcon(item)
                val badge = context.dp(17)
                if (replacement == null) {
                    tile.addView(context.caption(size = 13, color = Ui.card, bold = true).apply {
                        background = context.surface(Ui.red, 9)
                        gravity = Gravity.CENTER
                        text = "−"
                        includeFontPadding = false
                        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                    }, FrameLayout.LayoutParams(badge, badge, Gravity.TOP or Gravity.END))
                }
                val action = if (replacement == null) R.string.ui_unpin else R.string.ui_replace
                tile.contentDescription = context.getString(action) + " " + item.label
                tile.action(if (replacement != null) Ui.mint else 0) { editSlot(item.id) }
            }
            pins.addView(tile, side, side)
        }
        filter()
    }

    private fun filter() {
        val phrase = query.trim()
        rows.items = store.choices.filter {
            it.label.contains(phrase, ignoreCase = true) ||
                (it.children == null && it.id.substringBefore('/').contains(phrase, ignoreCase = true))
        }
        empty.visibility = if (rows.items.isEmpty()) VISIBLE else GONE
        rows.notifyDataSetChanged()
    }

    private fun ImageView.bindIcon(entry: Entry) {
        setImageDrawable(entry.icon.constantState?.newDrawable(resources) ?: entry.icon)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        alpha = if (entry.available) 1f else .6f
    }

    private inner class Choices : BaseAdapter() {
        var items: List<Entry> = emptyList()
        override fun getCount(): Int = items.size
        override fun getItem(position: Int): Entry = items[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val item = items[position]
            val row = convertView as? LinearLayout ?: context.row().apply {
                val iconSize = context.dp(40)
                val pad = context.dp(8)
                minimumHeight = context.dp(61)
                setPadding(pad, pad, pad, pad)
                addView(ImageView(context), iconSize, iconSize)
                fill(context.column().apply {
                    setPaddingRelative(context.dp(13), 0, context.dp(6), 0)
                    addView(context.caption(size = 16).apply {
                        maxLines = 2
                        ellipsize = android.text.TextUtils.TruncateAt.END
                    })
                    addView(context.caption(R.string.folder_suggested, 12, Ui.dim))
                })
                addView(context.button(R.string.folder_change) {}.apply {
                    minWidth = context.dp(48)
                    textSize = 14f
                })
                val badge = context.dp(34)
                addView(context.caption(size = 20).apply {
                    gravity = Gravity.CENTER
                    importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                }, badge, badge)
            }
            (row.getChildAt(0) as ImageView).bindIcon(item)
            val labels = row.getChildAt(1) as LinearLayout
            (labels.getChildAt(0) as TextView).text = item.label
            val suggested = store.isSuggestedFolder(item.id)
            labels.getChildAt(1).visibility = if (suggested) VISIBLE else GONE
            val edit = row.getChildAt(2)
            edit.visibility = if (store.isEditableFolder(item.id)) VISIBLE else GONE
            edit.contentDescription = context.getString(R.string.folder_edit) + " " + item.label
            edit.setOnClickListener { editFolder(item.id) }
            // Keep the rest of the row tappable even with a focusable Edit button.
            row.setOnClickListener { choose(item.id) }
            val pinned = item.id in store.prefs.pins
            val remove = pinned && pending == null
            val selected = item.id == pending
            val action = when {
                selected -> R.string.ui_cancel
                remove -> R.string.ui_unpin
                pinned -> R.string.ui_replace
                else -> R.string.ui_pin
            }
            row.contentDescription = context.getString(action) + " " + item.label
            row.stateDescription = if (suggested) context.getString(R.string.folder_suggested) else null
            (row.getChildAt(3) as TextView).apply {
                text = when {
                    selected -> "×"
                    remove -> "−"
                    pinned -> "↔"
                    else -> "+"
                }
                setTextColor(if (remove) Ui.red else Ui.teal)
                background = context.surface(if (remove) Ui.rose else Ui.mint, 20)
            }
            return row
        }
    }
}

