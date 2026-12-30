package com.jisrstudio.edgearc

import android.app.Activity
import android.app.AlertDialog
import android.graphics.drawable.ColorDrawable
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 35], qualifiers = "w360dp-h800dp-mdpi")
class FolderEditorTest {
    private val apps = listOf("Atlas", "Books", "Camera").map { name ->
        val pkg = "fixture.${name.lowercase()}"
        Entry("$pkg/$pkg.Main", name, ColorDrawable(Ui.mint))
    }

    private fun withApps(block: (Activity, Store) -> Unit) {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        val store = Store.get(activity)
        store.publishCatalog(listOf(AppCatalog(activity).allApps(apps)) + apps)
        try {
            block(activity, store)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private fun View.walk(): List<View> = if (this is ViewGroup)
        listOf(this) + (0 until childCount).flatMap { getChildAt(it).walk() } else listOf(this)

    private fun AlertDialog.views() = requireNotNull(window).decorView.walk()
    private fun AlertDialog.field(hint: Int) = views().filterIsInstance<EditText>()
        .single { it.hint.toString() == context.getString(hint) }
    private fun AlertDialog.list() = views().filterIsInstance<ListView>().single()
    private fun AlertDialog.choose(position: Int) {
        val list = list()
        val row = list.adapter.getView(position, null, list)
        assertTrue(list.performItemClick(row, position, list.adapter.getItemId(position)))
    }

    @Test fun searchPreservesSelectionOrderAndNeverShowsFoldersAsMembers() = withApps { activity, store ->
        var savedId: String? = null
        val dialog = showFolderEditor(activity, store, null) { savedId = it }
        val save = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        assertTrue(save.performClick())
        assertNull(savedId)
        assertTrue(dialog.isShowing)
        dialog.field(R.string.folder_name).setText("  Daily  ")
        assertEquals(apps.size, dialog.list().count)
        val query = dialog.field(R.string.ui_search)
        query.setText("camera")
        assertEquals(1, dialog.list().count)
        dialog.choose(0)
        query.setText("Atlas")
        dialog.choose(0)
        query.setText("")
        assertTrue(save.performClick())
        val id = requireNotNull(savedId)
        assertEquals("Daily", store.entry(id).label)
        assertEquals(listOf(apps[2].id, apps[0].id), store.folderMembers(id))

        val edit = showFolderEditor(activity, store, id) { assertEquals(id, it) }
        assertEquals("Daily", edit.field(R.string.folder_name).text.toString())
        assertEquals(apps.size, edit.list().count)
        edit.choose(0)
        edit.choose(1)
        edit.field(R.string.folder_name).setText("Weekend")
        edit.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        assertEquals("Weekend", store.entry(id).label)
        assertEquals(listOf(apps[2].id, apps[1].id), store.folderMembers(id))
    }

    @Test fun cancellingAnEditIsSafeAndDeleteRequiresConfirmation() = withApps { activity, store ->
        val id = requireNotNull(store.saveFolder(null, "Daily", listOf(apps[0].id)))
        val edit = showFolderEditor(activity, store, id) { fail("Unsaved edit") }
        edit.choose(1)
        edit.field(R.string.folder_name).setText("Another name")
        edit.cancel()
        assertEquals("Daily", store.entry(id).label)
        assertEquals(listOf(apps[0].id), store.folderMembers(id))

        val second = showFolderEditor(activity, store, id) { fail("Delete must not save") }
        val delete = second.views().filterIsInstance<TextView>().single {
            it.text.toString() == activity.getString(R.string.folder_delete)
        }
        assertTrue(delete.performClick())
        val confirm = requireNotNull(ShadowAlertDialog.getLatestAlertDialog())
        assertNotSame(second, confirm)
        assertTrue(store.isEditableFolder(id))
        confirm.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(store.isEditableFolder(id))
        assertFalse(second.isShowing)
    }
}
