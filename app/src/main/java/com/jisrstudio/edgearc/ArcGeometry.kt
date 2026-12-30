package com.jisrstudio.edgearc

import kotlin.math.*

internal data class Spot(val x: Float, val y: Float, val angle: Float = 0f) {
    fun distance(px: Float, py: Float) = hypot(x - px, y - py)
}

internal data class Fan(val start: Float, val count: Int, val step: Float, val margin: Float) {
    val last get() = start + (count - 1) * step
}

/** Absolute positions in the expanded window. All measurements crossing this boundary are pixels. */
internal class ArcGeometry(
    val l: Float, val t: Float, val r: Float, val b: Float, val d: Float,
    val left: Boolean, handleY: Float
) {
    val w = r - l
    val h = b - t
    val sign = if (left) 1f else -1f
    val x = if (left) l else r
    private val edgeSpace = min(h * .5f, 192 * d)
    val y = handleY.coerceIn(t + edgeSpace, max(t + edgeSpace, b - edgeSpace))
    val middle = (l + r) / 2f
    private val extent = if (h < 248*d) 72f else 65f
    private val verticalFit = if (extent == 72f) (h/2 - 24*d)/.952f else (h/2 - 26*d)/.91f
    val radius = minOf(151*d, verticalFit, w*.52f).coerceAtLeast(60*d)
    val outer = minOf(radius + 72*d, w - 31*d)
    val bin = Spot(middle, b - 46*d)
    fun point(angle: Float, radius: Float = this.radius): Spot {
        val a = angle * PI / 180.0
        return Spot(x + sign * radius * cos(a).toFloat(), y + radius * sin(a).toFloat(), angle)
    }
    fun roots(n: Int) = List(n) { i -> point(if(n <= 1) 0f else -extent + 2*extent*i/(n-1)) }
    fun fan(parentAngle: Float, n: Int): Fan {
        val step = max(17f, degrees(2*asin((25*d/outer).coerceIn(0f, .9f))))
        val margin = degrees(46*d/outer)
        fun limit(available: Float): Float =
            min(65f, degrees(asin(((available-25*d)/outer).coerceIn(0f,1f))) - margin).coerceAtLeast(0f)
        val above = limit(y-t)
        val below = limit(b-y)
        val count = minOf(n, 6, 1 + ((above+below)/step).toInt())
        val span = (count-1).coerceAtLeast(0)*step
        return Fan((parentAngle-span/2).coerceIn(-above,max(-above,below-span)),count,step,margin)
    }
    private fun degrees(radians: Float) = radians * (180f / PI.toFloat())

    fun magnet(px: Float, py: Float, armed: Boolean, slot: Spot? = null): Pickup {
        // Near the bottom of a compact display the bin approach can intersect a reorder target.
        if (slot != null && slot.distance(px,py) <= 24*d) return Pickup(px,py,48*d,false)
        val dy = py - py.coerceIn(bin.y - 36*d, bin.y)
        val distance = hypot(px - bin.x, dy)
        val captured = distance <= (if(armed) 39f else 33f)*d
        val q = (1 - (distance - 33*d)/(20*d)).coerceIn(0f, 1f)
        val pull = if(captured) 1f else .35f*q*q*(3-2*q)
        return Pickup(px + (bin.x-px)*pull,py + (bin.y - 45*d - py)*pull,(48f-23f*pull)*d,captured)
    }
}

internal data class Pickup(val x:Float, val y:Float, val diameter:Float, val armed:Boolean)

/** Separates a tap from a scroll even if the pointer returns to its starting point. */
internal class Slide(private val start:Float, private val density:Float, private val slop:Float,
                     private val limit:Int, private var stamp:Long) {
    var moved = false
        private set
    var position = start
        private set
    private var dy = 0f
    private var speed = 0f
    fun update(horizontal:Float, vertical:Float, time:Long) {
        if (!moved && hypot(horizontal,vertical)<=slop) return
        moved = true
        if (dy == vertical) return
        val dt = time - stamp
        val stride = 54*density
        val v = if (dt in 1..95) (dy-vertical)/(stride*dt) else 0f
        speed = if (dt>80) v else .35f*speed + .65f*v
        dy = vertical
        stamp = time
        position = (start-dy/stride).coerceIn(0f,limit.toFloat())
    }
    fun target(time:Long): Int {
        val drift = if(time-stamp < 85) (speed*115f).coerceIn(-3f,3f) else 0f
        var target = (position+drift).roundToInt()
        if(target.toFloat()==start && abs(dy)>14*density) target -= sign(dy).toInt()
        return target.coerceIn(0,limit)
    }
}
