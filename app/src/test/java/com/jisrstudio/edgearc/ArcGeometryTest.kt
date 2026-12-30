package com.jisrstudio.edgearc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ArcGeometryTest {
    private val densities = listOf(1f, 1.5f, 2.625f, 3.5f)
    private val screens = listOf(360 to 732, 320 to 480, 240 to 500, 640 to 320,
        520 to 250, 568 to 238, 540 to 232, 280 to 470, 952 to 706)
    private val tolerance = .002f

    // Non-zero insets catch accidental mixing of window-local and absolute coordinates.
    private fun geometry(w: Int, h: Int, d: Float, left: Boolean, anchor: Float): ArcGeometry =
        ArcGeometry(17 * d, 31 * d, (w + 17) * d, (h + 31) * d, d, left, (31 + anchor * h) * d)

    private fun checkCenter(g: ArcGeometry, p: Spot) {
        val clearance = minOf(p.x - g.l, g.r - p.x, p.y - g.t, g.b - p.y) / g.d
        assertTrue("Off-screen 48dp target at $p with ${clearance}dp clearance", clearance >= 24 - tolerance)
    }

    private fun checkSpacing(points: List<Spot>, density: Float, minimum: Float) {
        for (i in points.indices) for (j in 0 until i) {
            val gap = points[i].distance(points[j].x, points[j].y) / density
            assertTrue("Centers $i and $j just ${gap}dp apart", gap >= minimum - tolerance)
        }
    }

    @Test fun rootsMirrorWithoutReversingOrderAndFitWithinInsets() {
        for ((w, h) in screens) for (d in densities) for (anchor in listOf(0f, .38f, .56f, .66f, 1f)) {
            val left = geometry(w, h, d, true, anchor)
            val right = geometry(w, h, d, false, anchor)
            for (n in 0..6) {
                val a = left.roots(n)
                val b = right.roots(n)
                assertEquals(n, a.size)
                assertEquals(n, b.size)
                if (n == 1) assertEquals(left.y, a.single().y, tolerance)
                checkSpacing(a, d, 48f)
                for (i in a.indices) {
                    checkCenter(left, a[i])
                    checkCenter(right, b[i])
                    assertEquals(left.middle * 2, a[i].x + b[i].x, tolerance)
                    assertEquals(a[i].y, b[i].y, tolerance)
                    assertEquals(left.radius, a[i].distance(left.x, left.y), tolerance)
                    if (i > 0) assertTrue(a[i - 1].y < a[i].y)
                }
            }
        }
    }

    @Test fun folderCentersAndBothScrollTipsStayReachable() {
        for ((w, h) in screens) for (left in listOf(true, false)) for (d in densities) {
            for (anchor in listOf(.38f, .56f, .66f)) {
                val g = geometry(w, h, d, left, anchor)
                val roots = g.roots(6)
                for (parent in roots) for (n in listOf(0, 1, 4, 6, 7, 20, 500)) {
                    val f = g.fan(parent.angle, n)
                    if (n == 0) {
                        assertEquals(0, f.count)
                        continue
                    }
                    assertTrue(f.count in 1..minOf(n, 6))
                    val items = List(f.count) { g.point(f.start + it * f.step, g.outer) }
                    assertEquals(f.last, items.last().angle, tolerance)
                    items.forEach { checkCenter(g, it) }
                    checkSpacing(items + roots, d, 48f)
                    if (f.count < n) {
                        val before = g.point(f.start - f.margin, g.outer)
                        val after = g.point(f.last + f.margin, g.outer)
                        checkCenter(g, before)
                        checkCenter(g, after)
                        assertTrue(before.y < items.first().y && after.y > items.last().y)
                        checkSpacing(items + before + after, d, 44f)
                    }
                }
            }
        }
    }

    @Test fun largeFolderShowsSixWherePossibleAndUsesFewerInLandscape() {
        val upright = geometry(360, 730, 2f, false, .56f)
        val compact = geometry(640, 264, 2f, false, .56f)
        for (n in 1..20) assertEquals(minOf(n, 6), upright.fan(0f, n).count)
        assertTrue(compact.fan(0f, 20).count in 1..5)
        val centered = upright.fan(0f, 6)
        assertEquals(-centered.start, centered.last, tolerance)
    }

    @Test fun slidingOneRowAtATimeReachesEveryAppAndClampsAtBothEnds() {
        for ((w, h) in screens) for (d in densities) {
            val visible = geometry(w, h, d, false, .56f).fan(0f, 20).count
            val limit = 20 - visible
            for (start in 0..limit) for (direction in listOf(-1, 1)) {
                val slide = Slide(start.toFloat(), d, 8 * d, limit, 0)
                slide.update(0f, -54f * direction * d, 200)
                val next = (start + direction).coerceIn(0, limit)
                assertEquals(next.toFloat(), slide.position, tolerance)
                assertEquals(next, slide.target(300))
            }
        }
    }

    @Test fun crossingSlopCancelsATapEvenIfThePointerReturns() {
        val slide = Slide(3f, 2f, 16f, 14, 0)
        slide.update(2f, -12f, 100)
        assertFalse(slide.moved)
        assertEquals(3, slide.target(120))
        slide.update(0f, -54f, 200)
        assertTrue(slide.moved)
        assertEquals(3.5f, slide.position, tolerance)
        slide.update(0f, 0f, 320)
        assertTrue(slide.moved)
        assertEquals(3, slide.target(440))
    }

    @Test fun aFlingHasBoundedMomentumAndPausingCancelsIt() {
        val slide = Slide(6f, 1f, 8f, 14, 0)
        slide.update(0f, -54f, 10)
        assertTrue(slide.target(12) in 8..10)
        assertEquals(7, slide.target(150))
        for (limit in listOf(0, 1, 14)) {
            val fast = Slide(0f, 1f, 8f, limit, 0)
            fast.update(0f, -2000f, 10)
            assertEquals(limit, fast.target(11))
            fast.update(0f, 2000f, 22)
            assertEquals(0, fast.target(23))
        }
    }

    @Test fun aDropOnAPinAlwaysWinsOverTheMagnet() {
        for ((w,h) in screens) for (d in densities) for (left in listOf(true,false)) {
            val g = geometry(w,h,d,left,.66f)
            for (slot in g.roots(6)) for (armed in listOf(true,false)) {
                val drag = g.magnet(slot.x,slot.y,armed,slot)
                assertFalse(drag.armed)
                assertEquals(slot.x,drag.x,tolerance)
                assertEquals(slot.y,drag.y,tolerance)
            }
        }
    }

    @Test fun approachingTheBinNeverOvershootsAndLeavesAGapAboveTheLid() {
        for (d in densities) {
            val g = geometry(360, 740, d, false, .56f)
            val (x, y) = g.bin
            var previous = y - 221 * d
            var armed = false
            for (above in 220 downTo 0) {
                val pickup = g.magnet(x, y - above * d, armed)
                assertTrue(pickup.y + tolerance >= previous)
                assertTrue("Large jump as the lid opens", pickup.y - previous <= 14*d)
                if (armed) assertTrue(pickup.armed)
                previous = pickup.y
                armed = pickup.armed
            }
            assertTrue(armed)
            val docked = g.magnet(x + 12 * d, y, false)
            assertTrue(docked.armed)
            assertEquals(x, docked.x, tolerance)
            assertEquals(previous, docked.y, tolerance)
            val lidTop = y - 22 * d
            val iconBottom = docked.y + docked.diameter / 2
            assertTrue("Docked icon too close to lid", lidTop - iconBottom >= 8 * d)
        }
    }

    @Test fun fingerCanStopTwoCentimetresAwayAndStillSeeTheTrash() {
        for (d in densities) for (left in listOf(true, false)) {
            val g = geometry(360, 732, d, left, .56f)
            val (x, y) = g.bin
            assertEquals(g.middle, x, tolerance)
            for ((dx, dy) in listOf(-126 to 0, 126 to 0, -89 to -89, 89 to -89, 0 to -126, 0 to -171)) {
                val px = x + dx*d
                val py = y + dy*d
                val slot = g.roots(6).minBy { it.distance(px, py) }
                val drag = g.magnet(px, py, false, slot)
                assertTrue("Missed at $dx, $dy", drag.armed)
                assertEquals(x, drag.x, tolerance)
                assertEquals(y - 45*d, drag.y, tolerance)
            }
        }
    }

    @Test fun compactWindowsKeepReorderAndTrashApproachesSeparate() {
        for ((w, h) in screens + listOf(240 to 240, 280 to 300, 320 to 360))
            for (d in densities) for (left in listOf(true, false)) {
                val g = geometry(w, h, d, left, .66f)
                val slots = g.roots(6)
                checkCenter(g, g.bin)
                for (origin in slots) {
                    val bottom = slots.last().y
                    val slot = slots.minBy { it.distance(origin.x, bottom) }
                    val drag = g.magnet(origin.x, bottom, false, slot)
                    assertFalse("Captured during a straight drag on $w × $h", drag.armed)
                    assertEquals(origin.x, drag.x, tolerance)
                    assertEquals(bottom, drag.y, tolerance)
                }
                for (angle in 0..slots.last().angle.toInt()) {
                    val p = g.point(angle.toFloat(), g.radius + 24*d)
                    val slot = slots.minBy { it.distance(p.x, p.y) }
                    val drag = g.magnet(p.x, p.y, true, slot)
                    assertFalse("Captured during reorder on $w × $h", drag.armed)
                    assertEquals(p.x, drag.x, tolerance)
                    assertEquals(p.y, drag.y, tolerance)
                }
                for (above in 171 downTo 0 step 3) {
                    val px = g.bin.x
                    val py = g.bin.y - above*d
                    val slot = slots.minBy { it.distance(px, py) }
                    assertTrue("Blocked trash approach on $w × $h", g.magnet(px, py, false, slot).armed)
                }
            }
    }

    @Test fun straightDragFromTheEdgeOfAnyIconKeepsItsFullTouchArea() {
        for ((w, h) in screens) for (d in densities) for (left in listOf(true, false)) {
            val g = geometry(w, h, d, left, .66f)
            for (count in 2..6) {
                val slots = g.roots(count)
                for (start in slots) for (end in slots) {
                    val px = start.x + g.sign*23*d
                    val py = end.y + 23*d
                    val nearest = slots.minBy { it.distance(px, py) }
                    for (armed in listOf(false, true)) {
                        val drag = g.magnet(px, py, armed, nearest)
                        assertFalse("Captured near a reorder slot on ${w}x$h", drag.armed)
                        assertEquals(px, drag.x, tolerance)
                        assertEquals(py, drag.y, tolerance)
                    }
                }
            }
        }
    }

    @Test fun hoveringAtTheBoundaryDoesNotFlickerAndRetreatReleases() {
        val g = geometry(360, 720, 2.625f, true, .56f)
        val (x, y) = g.bin
        val boundary = x + 133 * g.d
        assertFalse(g.magnet(boundary, y, false).armed)
        assertTrue(g.magnet(boundary, y, true).armed)
        assertFalse(g.magnet(x + 140 * g.d, y, true).armed)
        val far = g.magnet(x + 172 * g.d, y, true)
        assertFalse(far.armed)
        assertEquals(x + 172 * g.d, far.x, tolerance)
        assertEquals(y, far.y, tolerance)
    }

    @Test fun layoutAcceptsEmptyOrSixUniquePinsAndRejectsInvalidLists() {
        val full = listOf("a", "b", "@all", "c", "d", "e")
        for (i in 0..6) assertTrue(PinOrder.valid(full.take(i)))
        assertFalse(PinOrder.valid(full + "f"))
        assertFalse(PinOrder.valid(listOf("@all", "a", "@all")))
        assertFalse(PinOrder.valid(listOf("a", " ")))
        assertTrue(PinOrder.remove(listOf("@all"), 0).isEmpty())
        assertSame(full, PinOrder.move(full, -1, 1))
        assertSame(full, PinOrder.move(full, 1, full.size))
        assertSame(full, PinOrder.move(full, 2, 2))
        assertSame(full, PinOrder.remove(full, full.size))
    }

    @Test fun moveAndRemovePreserveTheOriginalLayoutForUndo() {
        val pins = mutableListOf("a", "b", "@all", "c", "d", "e")
        val snapshot = pins.toList()
        for (from in pins.indices) {
            val remaining = snapshot.filterIndexed { index, _ -> index != from }
            assertEquals(remaining, PinOrder.remove(pins, from))
            for (to in pins.indices) {
                val moved = PinOrder.move(pins, from, to)
                assertEquals(snapshot[from], moved[to])
                assertEquals(remaining, PinOrder.remove(moved, to))
                assertEquals(snapshot, PinOrder.move(moved, to, from))
                assertEquals(snapshot, pins)
            }
        }
    }
}
