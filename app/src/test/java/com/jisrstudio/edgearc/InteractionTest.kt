package com.jisrstudio.edgearc

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31,35], qualifiers = "w360dp-h800dp-mdpi")
class InteractionTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val state get() = Store.get(app)
    private fun View.walk(): List<View> = if (this is ViewGroup)
        listOf(this) + (0 until childCount).flatMap { getChildAt(it).walk() } else listOf(this)
    private fun View.findText(label:String): View = walk().firstOrNull { (it as? TextView)?.text.toString()==label }
        ?: error("No $label in " + walk().mapNotNull { (it as? TextView)?.text })
    private fun View.clickParent() {
        var v: View = this
        while (!v.isClickable) v = v.parent as View
        assertTrue(v.performClick())
    }

    @Test fun firstRunThenSettings() {
        state.update { Prefs(pins=listOf(Store.ALL)) }
        val activity = Robolectric.buildActivity(ArcActivity::class.java).setup()
        val root = activity.get().window.decorView
        root.findText("Not now").clickParent()
        assertTrue(state.prefs.setup)
        assertFalse(state.prefs.enabled)
        root.findText("Open with").clickParent()
        root.findText("Tap")
        root.findText("Folder close button").clickParent()
        root.findText("Square")
        root.findText("Manage apps").clickParent()
        assertTrue(root.walk().any { (it as? android.widget.EditText)?.hint == "Search apps" })
        activity.pause().stop().destroy()
    }

    @Test fun appearancePreviewSitsBesideItsSwitches() {
        state.update { Prefs(setup=true,pins=listOf(Store.ALL)) }
        val page = settingsPage(app,state,{},{},{}) as ViewGroup
        draw(page)
        fun bounds(v: View) = Rect().also {
            v.getDrawingRect(it)
            page.offsetDescendantRectToMyCoords(v,it)
        }
        val preview = bounds(page.walk().filterIsInstance<ArcPreview>().single())
        val rows = listOf("Arc panel","Arc line","App names").map { label ->
            bounds(page.walk().single { it.contentDescription == label })
        }
        assertFalse(preview.isEmpty)
        assertTrue(rows.all { !it.isEmpty && it.right <= preview.left })
        val middle = (rows.first().top + rows.last().bottom)/2f
        assertEquals(middle,preview.exactCenterY(),app.dp(4).toFloat())
    }

    @Test fun appearanceControlsAndPreviewChangePreferences() {
        state.update { Prefs(setup=true,pins=listOf(Store.ALL)) }
        val page = settingsPage(app,state,{},{},{})
        page.findText("Arc panel").clickParent()
        assertFalse(state.prefs.panel)
        page.findText("Arc line").clickParent()
        assertFalse(state.prefs.line)
        page.findText("App names").clickParent()
        assertFalse(state.prefs.names)
        assertTrue(page.walk().filterIsInstance<ArcPreview>().single().performClick())
        assertTrue(state.prefs.left)
    }

    private class Host : ArcHost {
        var active = false
        var opened: String? = null
        override fun expand() { active = true }
        override fun collapse() { active = false }
        override fun position(left: Boolean, height: Float) {}
        override fun launch(item: Entry) { check(!active); opened = item.id }
        override fun info(item: Entry) {}
        override fun openManager() {}
    }
    private fun draw(v: View) {
        fun size(px: Int) = View.MeasureSpec.makeMeasureSpec(px,View.MeasureSpec.EXACTLY)
        v.measure(size(360),size(800))
        v.layout(0,0,360,800)
        v.draw(Canvas(Bitmap.createBitmap(360,800,Bitmap.Config.ARGB_8888)))
    }
    private fun View.touch(action:Int,x:Float,y:Float) {
        val t=SystemClock.uptimeMillis()
        val e=MotionEvent.obtain(t,t,action,x,y,0)
        dispatchTouchEvent(e)
        e.recycle()
    }
    private fun View.tap(x:Float,y:Float) { touch(0,x,y);touch(1,x,y) }

    @Test fun pullAndReleaseThenFolderBackAndDismiss() {
        state.update { Prefs(setup=true,swipe=true,pins=listOf(Store.ALL)) }
        val host = Host()
        val v = ArcView(app,host)
        v.touch(0,355f,448f)
        v.touch(2,315f,448f)
        v.touch(1,315f,448f)
        assertTrue(host.active)
        draw(v)
        val icon = v.walk().first { it.contentDescription == "All apps" }
        v.tap(icon.x+24,icon.y+24)
        draw(v)
        assertTrue(v.walk().any { it.contentDescription == "Close folder" })
        v.back()
        draw(v)
        assertTrue(host.active)
        assertTrue(v.walk().any { it.contentDescription == "All apps" })
        v.tap(20f,200f)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
        assertFalse(host.active)
        assertNull(host.opened)
    }
    @Test @Config(sdk = [35])
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun folderOpensAndClosesGraduallyAndCanReverseWithoutGhostTargets() {
        val host = Host()
        val v = ArcView(app, host)
        val icon = state.entry(Store.ALL).icon
        val members = List(12) { Entry("test.app$it/Test", "App $it", icon) }
        state.update { Prefs(setup = true, pins = listOf(Store.ALL)) }
        state.publishCatalog(listOf(AppCatalog(app).allApps(members)) + members)
        v.refresh()
        fun frame(delay: Long, seek: Long? = null): Bitmap {
            // Robolectric normally drains a whole animation in a single idle().
            if (seek != null) {
                val animator = ArcView::class.java.getDeclaredField("folderAnim").apply {
                    isAccessible = true
                }.get(v) as android.animation.ValueAnimator
                assertTrue(animator.isStarted)
                assertEquals(delay, animator.duration)
                animator.currentPlayTime = seek
            } else Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(delay))
            draw(v)
            val image = Bitmap.createBitmap(360,800,Bitmap.Config.ARGB_8888)
            v.draw(Canvas(image))
            return image
        }
        fun tap(label: String) = v.walk().single { it.contentDescription == label }.performClick()
        v.performClick()
        val resting = frame(600)
        tap("All apps")
        val opening = frame(360, seek = 96)
        val opened = frame(500)
        assertFalse(opening.sameAs(resting))
        assertFalse(opening.sameAs(opened))
        tap("Close folder")
        assertFalse(v.walk().any { it.contentDescription == "App 0" })
        val closing = frame(280, seek = 96)
        assertFalse(closing.sameAs(opened))
        assertFalse(closing.sameAs(resting))
        tap("All apps")
        assertTrue(opened.sameAs(frame(500)))
        v.back()
        assertTrue(resting.sameAs(frame(500)))
        assertTrue(host.active)
        tap("All apps")
        frame(360, seek = 80)
        v.reset()
        frame(500)
        assertFalse(host.active)
        assertFalse(v.walk().any { it.contentDescription == "Close folder" })
    }

    @Test fun focusedSearchHidesOnlyWhileTheEditorIsInFront() {
        state.update { Prefs(setup = true) }
        val controller = Robolectric.buildActivity(ArcActivity::class.java).setup()
        val activity = controller.get()
        val root = activity.window.decorView
        root.findText("Manage apps").clickParent()
        val field = root.walk().filterIsInstance<android.widget.EditText>().first()
        field.requestFocus()
        assertTrue(state.searchActive)
        controller.pause()
        assertFalse(state.searchActive)
        controller.resume()
        assertTrue(state.searchActive)
        root.findText("Done").clickParent()
        assertFalse(state.searchActive)
        controller.pause().stop().destroy()
    }

    @Test fun dragRemovalAndUndo() {
        state.update { Prefs(setup=true,swipe=false,pins=listOf(Store.ALL)) }
        val host = Host()
        val v = ArcView(app,host)
        val observer = { v.refresh() }
        state.observe(observer)
        v.tap(354f,448f)
        draw(v)
        val icon = v.walk().first { it.contentDescription == "All apps" }
        v.touch(0,icon.x+24,icon.y+24)
        val metrics = app.getSystemService(android.view.WindowManager::class.java)!!.currentWindowMetrics
        val y = metrics.bounds.height() - metrics.windowInsets.getInsetsIgnoringVisibility(
            android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.mandatorySystemGestures()).bottom - 46f
        val x = metrics.bounds.width()*.5f
        v.touch(2,x,y)
        draw(v)
        v.touch(1,x,y)
        assertTrue(state.prefs.pins.isEmpty())
        draw(v)
        v.walk().first { it.contentDescription?.toString()?.contains("Undo")==true }.performClick()
        assertEquals(listOf(Store.ALL),state.prefs.pins)
        state.unobserve(observer)
        v.dispose()
    }
    @Test fun tapAndDragThroughALongFolder() {
        state.update { Prefs(setup=true,swipe=false,pins=listOf(Store.ALL)) }
        val host = Host()
        val v = ArcView(app,host)
        val icon = state.entry(Store.ALL).icon
        // Only this test instance has synthetic entries. The release APK uses Android's app catalog.
        val members = List(20) { Entry("fixture-$it", "App $it", icon) }
        val testFolder = state.entry(Store.ALL).copy(children = members)
        val snapshot = ArcView::class.java.getDeclaredField("pins").apply { isAccessible=true }
        snapshot.set(v, listOf(testFolder))
        fun waitFrame() {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
            draw(v)
        }
        fun find(text: String) = v.walk().firstOrNull { it.contentDescription == text }
        fun tapText(text: String) {
            val target = find(text) ?: error("No target $text")
            v.tap(target.x+target.width/2,target.y+target.height/2)
            waitFrame()
        }
        v.tap(355f,448f)
        waitFrame()
        tapText("All apps")
        assertNotNull(find("App 0"))
        assertNull(find("Show previous app"))
        tapText("Show next app")
        assertNull(find("App 0"))
        assertNotNull(find("App 6"))
        tapText("Show previous app")
        assertNotNull(find("App 0"))
        val member = find("App 3")!!
        val x = member.x+24
        val y = member.y+24
        v.touch(0,x,y)
        v.touch(2,x,y-108)
        v.touch(1,x,y-108)
        waitFrame()
        assertNull(host.opened)
        assertNotNull(find("Show previous app"))
        assertNull(find("App 0"))
        var count = 0
        while (find("Show next app") != null && count++ < 20) tapText("Show next app")
        assertNull(find("Show next app"))
        assertNotNull(find("App 19"))
        tapText("App 19")
        assertEquals("fixture-19",host.opened)
        assertFalse(host.active)
    }

    @Test fun quickSettingsHasNoDoneAndDismissesOutside() {
        state.update { Prefs(setup=true,swipe=true,pins=listOf(Store.ALL)) }
        val host = Host()
        val controller = Robolectric.buildActivity(android.app.Activity::class.java).setup()
        val v = ArcView(controller.get(),host)
        controller.get().setContentView(v)
        v.performLongClick()
        draw(v)
        assertTrue(host.active)
        assertFalse(v.walk().any { (it as? TextView)?.text == "Done" })
        v.findText("Handle side").clickParent()
        v.findText("Left")
        assertTrue(state.prefs.left)
        v.findText("Folder close button").clickParent()
        v.findText("Square")
        assertFalse(state.prefs.circle)
        v.tap(2f,6f)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
        assertFalse(host.active)
        val page = settingsPage(app,state,{},{},{})
        page.findText("Left")
        page.findText("Handle side").clickParent()
        assertFalse(state.prefs.left)
        controller.pause().stop().destroy()
    }

    @Test fun folderCreatedFromManageAppsPinsAndOpensWithItsOwnContents() {
        val controller = Robolectric.buildActivity(android.app.Activity::class.java).setup()
        val activity = controller.get()
        val icon = state.entry(Store.ALL).icon
        val members = listOf("com.android.chrome", "com.whatsapp", "example.maps").mapIndexed { i,pkg ->
            Entry("$pkg/$pkg.Main","Item $i",icon)
        }
        state.update { Prefs(setup=true, pins=listOf(Store.ALL)) }
        state.publishCatalog(listOf(AppCatalog(app).allApps(members)) + members)
        val editor = PinEditor(activity,state,"") {}
        activity.setContentView(editor)
        draw(editor)
        editor.findText("Google")
        editor.findText("Social media")
        editor.findText("New folder").clickParent()
        val dialog = requireNotNull(org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog())
        val inputs = requireNotNull(dialog.window).decorView.walk()
        inputs.filterIsInstance<android.widget.EditText>().first { it.hint == "Folder name" }.setText("Travel")
        val list = inputs.filterIsInstance<android.widget.ListView>().single()
        assertTrue(list.performItemClick(list.adapter.getView(2,null,list),2,2L))
        dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick()
        assertEquals(2, state.prefs.pins.size)
        val id = state.prefs.pins.last()
        assertEquals("Travel", state.entry(id).label)
        assertEquals(listOf(members.last()), state.entry(id).children)
        val host = Host()
        val arc = ArcView(activity,host)
        activity.setContentView(arc)
        arc.performClick()
        draw(arc)
        arc.walk().single { it.contentDescription == "Travel" }.performClick()
        draw(arc)
        val labels = arc.walk().mapNotNull { it.contentDescription }
        assertTrue(labels.contains("Item 2"))
        assertFalse(labels.contains("Item 0"))
        arc.walk().single { it.contentDescription == "Item 2" }.performClick()
        assertEquals(members.last().id, host.opened)
        controller.pause().stop().destroy()
    }
}
