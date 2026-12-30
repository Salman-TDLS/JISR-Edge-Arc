package com.jisrstudio.edgearc

/**
 * During a drag, the pins and hit regions keep their original indices.
 * The gap moves between the fixed slots, so an icon moving under the
 * fingertip cannot feed back into the next placement decision.
 */
internal class DragSlots(val source: Int) {
    var gap = source
        private set

    fun position(index: Int): Int = when {
        index == source -> gap
        index in source + 1..gap -> index - 1
        index in gap until source -> index + 1
        else -> index
    }

    fun destination(g: ArcGeometry, roots: List<Spot>, finger: Spot): Int {
        // A straight vertical drag also works from the ends of the curved panel.
        val inward = (finger.x - g.x) * g.sign
        if (inward !in 0f..(g.radius + 72*g.d) ||
            finger.y < roots.first().y - 44*g.d || finger.y > roots.last().y + 44*g.d)
            return source

        var target = gap
        // Allow a little movement back across each midpoint before reversing.
        val tolerance = 3*g.d
        while (target < roots.lastIndex &&
            finger.y > (roots[target].y + roots[target + 1].y)/2 + tolerance) target++
        while (target > 0 &&
            finger.y < (roots[target - 1].y + roots[target].y)/2 - tolerance) target--
        return target
    }

    fun moveTo(target: Int) { gap = target }
}
