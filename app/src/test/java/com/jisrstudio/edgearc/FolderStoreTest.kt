package com.jisrstudio.edgearc

import android.content.Context
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 35])
class FolderStoreTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val store get() = Store.get(app)
    private val catalog get() = AppCatalog(app)

    private fun component(pkg: String) = "$pkg/$pkg.Main"

    private fun apps(vararg packages: String): List<Entry> =
        packages.map { Entry(component(it), it, store.entry(Store.ALL).icon) }

    private fun Store.show(entries: List<Entry>) {
        publishCatalog(listOf(catalog.allApps(entries)) + entries)
    }

    // Read the on-disk preferences through a fresh instance, before its asynchronous scan.
    private fun restart(): Store = Store::class.java.getDeclaredConstructor(Context::class.java)
        .apply { isAccessible = true }.newInstance(app)

    @Test fun suggestionsUseLaunchableAppsAndAllAppsNeverNestsFolders() {
        val apps = apps("com.google.android.gm", "com.android.chrome", "org.adaway",
            "com.whatsapp", "com.instagram.android", "example.whatsapp", "com.google.androidish")
        store.show(apps)
        val custom = requireNotNull(store.saveFolder(null, "Test", listOf(apps.last().id)))
        val folders = store.choices.takeWhile { it.children != null }
        assertEquals(5, folders.size)
        assertEquals(Store.ALL, folders[0].id)
        assertEquals(custom, folders[1].id)
        assertTrue(folders.drop(2).all { store.isSuggestedFolder(it.id) })
        assertEquals(apps.take(2), folders[2].children)
        assertEquals(apps.subList(2, 3), folders[3].children)
        assertEquals(apps.subList(3, 5), folders[4].children)
        assertEquals(apps, store.entry(Store.ALL).children)
        assertEquals(apps, store.choices.drop(5))
        assertFalse(store.isEditableFolder(Store.ALL))
        assertFalse(store.isEditableFolder(apps.first().id))
    }

    @Test fun suggestionsStayLiveUntilEditedAndNeverReappearAfterDeletion() {
        val apps = apps("com.whatsapp", "com.instagram.android", "com.discord")
        store.show(apps.take(1))
        val id = store.choices.single { store.isSuggestedFolder(it.id) }.id
        store.setPins(listOf(id, Store.ALL))
        store.show(apps)
        assertEquals(apps, store.entry(id).children)
        assertEquals(id, store.saveFolder(id, "Friends", listOf(apps[1].id)))
        assertFalse(store.isSuggestedFolder(id))
        val restored = restart()
        restored.show(apps)
        assertEquals(listOf(id, Store.ALL), restored.prefs.pins)
        assertEquals("Friends", restored.entry(id).label)
        assertEquals(listOf(apps[1]), restored.entry(id).children)
        restored.deleteFolder(id)
        restored.undo()
        assertEquals(listOf(Store.ALL), restored.prefs.pins)
        val deleted = restart()
        deleted.show(apps)
        assertFalse(deleted.choices.any { it.id == id })
        assertEquals(listOf(Store.ALL), deleted.prefs.pins)
    }

    @Test fun largeFolderSurvivesRestartUnpinUndoAndTemporaryRemoval() {
        val apps = apps(*Array(24) { "example.app$it" })
        val ids = apps.reversed().map { it.id }
        store.show(apps)
        val id = requireNotNull(store.saveFolder(null, "  مجموعة  ", ids + ids.last()))
        store.setPins(listOf(apps.first().id, id))
        store.remove(1)
        assertTrue(store.isEditableFolder(id))
        store.undo()
        val restored = restart()
        assertEquals(listOf(apps.first().id, id), restored.prefs.pins)
        assertEquals("مجموعة", restored.entry(id).label)
        restored.show(apps.drop(1))
        assertEquals(ids, restored.folderMembers(id))
        assertEquals(apps.drop(1).reversed(), restored.entry(id).children)
        restored.show(apps)
        assertEquals(apps.reversed(), restored.entry(id).children)
        restored.remove(1)
        restored.deleteFolder(id)
        restored.undo()
        assertFalse(restored.canUndo)
        assertEquals(listOf(apps.first().id), restored.prefs.pins)
    }

    @Test fun builtInFolderAndApplicationsCannotBeEditedOrNested() {
        val apps = apps("example.news", "example.games")
        store.show(apps)
        val ids = apps.map { it.id }
        val folder = requireNotNull(store.saveFolder(null, "News", ids))
        assertNull(store.saveFolder(null, " ", ids))
        assertNull(store.saveFolder(null, "Empty", emptyList()))
        assertNull(store.saveFolder(null, "Nested", listOf(folder)))
        assertNull(store.saveFolder(null, "All", listOf(Store.ALL)))
        assertNull(store.saveFolder(null, "App", listOf(component(app.packageName))))
        assertNull(store.saveFolder(Store.ALL, "All", ids))
        assertNull(store.saveFolder(ids[0], "App", ids))
        store.deleteFolder(Store.ALL)
        assertEquals(apps, store.entry(Store.ALL).children)
        assertEquals(listOf(Store.ALL), store.prefs.pins)
    }
}
