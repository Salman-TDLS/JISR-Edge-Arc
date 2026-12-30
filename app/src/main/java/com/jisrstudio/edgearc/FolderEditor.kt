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
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView

/** Work on a draft. Search, Cancel and Back must never change a pinned folder. */
internal fun showFolderEditor(
    context: Context,
    store: Store,
    id: String?,
    onSaved: (String) -> Unit
): AlertDialog {
    val draft = FolderDraft(context, store, id)
    val dialog = AlertDialog.Builder(context, R.style.EdgePrompt)
        .setTitle(if (id == null) R.string.folder_new else R.string.folder_edit)
        .setView(draft)
        .setNegativeButton(R.string.ui_cancel, null)
        .setPositiveButton(R.string.folder_save, null)
        .show()
    // Set the listener after show() so validation can leave the dialog open.
    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
        val saved = draft.save() ?: return@setOnClickListener
        dialog.dismiss()
        onSaved(saved)
    }
    if (id != null) {
        var confirmation: AlertDialog? = null
        draft.delete.setOnClickListener {
            confirmation = AlertDialog.Builder(context, R.style.EdgePrompt)
                .setTitle(R.string.folder_delete)
                .setMessage(R.string.folder_delete_body)
                .setNegativeButton(R.string.ui_cancel, null)
                .setPositiveButton(R.string.folder_delete) { _, _ ->
                    store.deleteFolder(id)
                    dialog.dismiss()
                }.show()
        }
        dialog.setOnDismissListener { confirmation?.dismiss() }
    }
    return dialog
}

private class FolderDraft(
    context: Context,
    private val store: Store,
    private val folderId: String?
) : LinearLayout(context) {
    private val selected = LinkedHashSet(folderId?.let(store::folderMembers).orEmpty())
    private val name = field(R.string.folder_name, EditorInfo.IME_ACTION_NEXT)
    private val query = field(R.string.ui_search, EditorInfo.IME_ACTION_SEARCH)
    private val count = context.caption(size = 14, color = Ui.dim)
    val delete = context.button(R.string.folder_delete) {}
    private val empty = context.caption(R.string.ui_empty, 15, Ui.dim)
    private val apps = Members()
    private val list = ListView(context)

    init {
        orientation = VERTICAL
        val inset = context.dp(18)
        setPadding(inset, context.dp(8), inset, 0)
        isFocusableInTouchMode = true
        requestFocus()
        if (folderId != null) {
            name.setText(store.entry(folderId).label)
            name.setSelection(name.length())
        }
        addView(name)
        addView(query, LayoutParams(Ui.match, Ui.wrap).apply { topMargin = context.dp(8) })
        query.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                filter()
                list.setSelection(0)
            }
        })
        query.setOnEditorActionListener { _, action, _ ->
            if (action != EditorInfo.IME_ACTION_SEARCH) return@setOnEditorActionListener false
            context.getSystemService(InputMethodManager::class.java)
                ?.hideSoftInputFromWindow(windowToken, 0)
            true
        }
        addView(context.row().apply {
            minimumHeight = context.dp(44)
            count.accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
            count.setPaddingRelative(context.dp(8), 0, 0, 0)
            fill(count)
            if (folderId != null) {
                delete.setTextColor(Ui.red)
                addView(delete)
            }
        })
        empty.gravity = Gravity.CENTER
        addView(empty, Ui.match, context.dp(56))
        list.divider = ColorDrawable(Ui.line)
        list.dividerHeight = 1
        list.adapter = apps
        list.setOnItemClickListener { _, _, position, _ ->
            val member = apps.getItem(position)
            if (!selected.remove(member.id) && member.available) selected.add(member.id)
            if (selected.isNotEmpty()) query.error = null
            filter()
        }
        // Keep the dialog compact on tall screens and let this list shrink for the keyboard.
        addView(list, LayoutParams(Ui.match, context.dp(270), 1f))
        bindStore(store) { filter() }
    }

    private fun field(hint: Int, action: Int) = EditText(context).apply {
        trackEditing(store)
        setHint(hint)
        setTextColor(Ui.ink)
        setHintTextColor(Ui.dim)
        textSize = 16f
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        setSingleLine()
        imeOptions = action or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        minHeight = context.dp(48)
        background = context.surface(Ui.paper, 20)
        val inset = context.dp(14)
        setPadding(inset, context.dp(8), inset, context.dp(8))
    }

    private fun filter() {
        val text = query.text.toString().trim()
        // Include unavailable members while editing so they can also be removed.
        val unavailable = selected.map(store::entry).filterNot { it.available }
        apps.items = (unavailable + store.choices).filter {
            it.children == null && (it.label.contains(text, ignoreCase = true) ||
                it.id.substringBefore('/').contains(text, ignoreCase = true))
        }
        empty.visibility = if (apps.items.isEmpty()) VISIBLE else GONE
        count.text = context.getString(R.string.folder_count, selected.size)
        apps.notifyDataSetChanged()
    }

    fun save(): String? {
        val label = name.text.toString().trim()
        val saved = if (label.isNotBlank() && selected.isNotEmpty())
            store.saveFolder(folderId, label, selected.toList()) else null
        if (saved == null) {
            val invalid = if (label.isBlank()) name else query
            invalid.requestFocus()
            invalid.error = context.getString(R.string.folder_invalid)
        }
        return saved
    }

    private inner class Members : BaseAdapter() {
        var items = emptyList<Entry>()
        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val item = getItem(position)
            val row = convertView as? MemberRow ?: MemberRow(context)
            row.bind(item, item.id in selected)
            return row
        }
    }
}

private class MemberRow(context: Context) : LinearLayout(context) {
    private val icon = ImageView(context)
    private val label = context.caption()
    private val mark = context.caption(size = 16, color = Ui.card, bold = true)
    private var checked = false

    init {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = context.dp(54)
        val inset = context.dp(8)
        setPadding(inset, inset, inset, inset)
        icon.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        addView(icon, context.dp(34), context.dp(34))
        label.setPaddingRelative(context.dp(12), 0, inset, 0)
        fill(label)
        mark.gravity = Gravity.CENTER
        mark.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        addView(mark, context.dp(26), context.dp(26))
    }

    fun bind(item: Entry, included: Boolean) {
        checked = included
        label.text = item.label
        icon.setImageDrawable(item.icon.constantState?.newDrawable(resources) ?: item.icon)
        mark.background = context.surface(if (checked) Ui.teal else Ui.mint, 13)
        mark.text = if (checked) "✓" else ""
        contentDescription = item.label
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.CheckBox"
        info.isCheckable = true
        info.isChecked = checked
    }
}
