package com.jisrstudio.edgearc

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

class DragSlotsTest {
    @Test fun everyPreviewOnBothEdgesMatchesTheOrderSavedOnRelease() {
        for (left in listOf(true, false)) for (count in 1..PinOrder.LIMIT) {
            val g = ArcGeometry(0f, 0f, 360f, 800f, 1f, left, 448f)
            val roots = g.roots(count)
            val ids = List(count) { it.toString() }
            for (from in roots.indices) {
                val drag = DragSlots(from)
                for (to in roots.indices + roots.indices.reversed()) {
                    val straight = Spot(roots[from].x, roots[to].y)
                    drag.moveTo(drag.destination(g, roots, straight))
                    assertEquals(to, drag.gap)
                    assertEquals(PinOrder.move(ids, from, to), ids.indices.sortedBy(drag::position).map(ids::get))
                }
                assertEquals(from, drag.destination(g, roots, Spot(g.middle, g.t)))
            }
        }
    }

    @Test fun smallHandMovementsDoNotRepeatedlySwitchTheGap() {
        val g = ArcGeometry(0f, 0f, 360f, 800f, 1f, false, 448f)
        val roots = g.roots(6)
        val drag = DragSlots(2)
        fun move(delta: Float): Int {
            drag.moveTo(drag.destination(g, roots, Spot(roots[2].x, g.y + delta)))
            return drag.gap
        }
        assertEquals(2, move(2f))
        assertEquals(3, move(5f))
        assertEquals(3, move(-2f))
        assertEquals(2, move(-5f))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 35], qualifiers = "w360dp-h800dp-mdpi")
class LiveReorderTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val store get() = Store.get(app)
    private val ids = listOf(Store.ALL) + List(5) { "fixture.app$it/fixture.app$it.Main" }
    private val host = object : ArcHost {
        override fun expand() {}
        override fun collapse() {}
        override fun position(left: Boolean, height: Float) {}
        override fun launch(item: Entry) = error("Unexpected launch")
        override fun info(item: Entry) = error("Unexpected info")
        override fun openManager() = error("Unexpected settings")
    }

    private fun drag(left: Boolean, from: Int, cancel: Boolean) {
        store.update { Prefs(setup = true, swipe = false, left = left, pins = ids) }
        val view = ArcView(app, host)
        var changes = 0
        val observer = { changes++; view.refresh() }
        store.observe(observer)
        try {
            view.performClick()
            fun size(px: Int) = View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY)
            view.measure(size(360), size(800))
            view.layout(0, 0, 360, 800)
            val canvas = Canvas(Bitmap.createBitmap(360, 800, Bitmap.Config.ARGB_8888))
            view.draw(canvas)
            val roots = ids.map { id ->
                val v = (0 until view.childCount).map(view::getChildAt)
                    .first { it.contentDescription == store.entry(id).label }
                Spot(v.x + v.width/2, v.y + v.height/2)
            }
            val start = SystemClock.uptimeMillis()
            fun touch(action: Int, y: Float) {
                val e = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, roots[from].x, y, 0)
                view.dispatchTouchEvent(e)
                e.recycle()
                view.draw(canvas)
            }
            touch(MotionEvent.ACTION_DOWN, roots[from].y)
            // Run the posted hold callback on this detached overlay, then keep the same finger down.
            val hold = ArcView::class.java.getDeclaredField("hold").apply { isAccessible = true }
            (hold.get(view) as Runnable).run()
            touch(MotionEvent.ACTION_MOVE, roots[5 - from].y)
            val slots = ArcView::class.java.getDeclaredField("slots").apply { isAccessible = true }
            assertEquals(5 - from, (slots.get(view) as DragSlots).gap)
            val y = (roots[2].y + roots[3].y)/2 + 7f
            assertTrue(roots.all { it.distance(roots[from].x, y) > 26f })
            touch(MotionEvent.ACTION_MOVE, y)
            assertEquals(3, (slots.get(view) as DragSlots).gap)
            assertEquals(ids, store.prefs.pins)
            assertEquals(0, changes)
            touch(if (cancel) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP, y)
            assertEquals(if (cancel) 0 else 1, changes)
            if (!cancel) {
                assertEquals(PinOrder.move(ids, from, 3), store.prefs.pins)
                store.undo()
            }
            assertEquals(ids, store.prefs.pins)
        } finally {
            store.unobserve(observer)
            view.dispose()
        }
    }

    @Test fun moveFolderFromTopAfterHold() = drag(left = false, from = 0, cancel = false)
    @Test fun moveAppFromBottomAfterHold() = drag(left = true, from = 5, cancel = false)
    @Test fun cancelledDragPersistsNothing() = drag(left = false, from = 5, cancel = true)
}
