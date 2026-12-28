package io.github.ducanhdz208.orbit.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Where an orb floats: its middle, seen from the middle of the field, and its size. All in dp. */
data class Spot(val x: Float, val y: Float, val size: Float)

/**
 * Lays chats out around the person: who wrote last is close and large, who has been quiet is far and
 * small. Within a ring people keep their order, so that they stay about where the hand remembers them.
 */
object Field {

    /** Below each orb stands a name. */
    const val LABEL = 24f
    private const val LABEL_WIDTH = 76f
    private const val GAP = 6f
    private const val CENTRE = 74f

    private const val MOST = 16

    /** [turn] is how far the first seat is from the right, in seats. A heavy orb gives way less than a light one. */
    private class Ring(val seats: Int, val size: Float, val reach: Float, val turn: Float, val weight: Float)

    // Found by trying: these leave room for 16 on phones from 360 dp up, see FieldTest.
    private val rings = listOf(Ring(4, 80f, 0.55f, 0.5f, 3f), Ring(6, 62f, 1f, 0f, 1.6f), Ring(Int.MAX_VALUE, 54f, 1f, 0.25f, 1f))

    private class Body(val size: Float, val weight: Float, var x: Float, var y: Float) {
        val width = max(size, LABEL_WIDTH) + GAP
        val height = size + LABEL + GAP
    }

    fun sizeOf(rank: Int): Float {
        var left = rank
        for (ring in rings) if (left < ring.seats) return ring.size else left -= ring.seats
        return rings.last().size
    }

    /** How many orbs fit without touching. The others are in the list. */
    fun room(width: Float, height: Float): Int {
        var count = 0
        while (count < MOST && settled(List(count + 1) { "$it" }, width, height).second) count++
        return count
    }

    /** One spot for each of [ids], which come closest first. */
    fun place(ids: List<String>, width: Float, height: Float): List<Spot> = settled(ids, width, height).first

    private fun settled(ids: List<String>, width: Float, height: Float): Pair<List<Spot>, Boolean> {
        val bodies = arrayOfNulls<Body>(ids.size)
        var from = 0
        for (ring in rings) {
            val to = min(ids.size, if (ring.seats == Int.MAX_VALUE) ids.size else from + ring.seats)
            val members = (from until to).sortedBy { direction(ids[it]) }
            members.forEachIndexed { seat, index ->
                val angle = 2 * PI.toFloat() * (seat + ring.turn) / members.size
                val halfWidth = width / 2 - max(ring.size, LABEL_WIDTH) / 2
                val halfHeight = height / 2 - (ring.size + LABEL) / 2
                bodies[index] = Body(ring.size, ring.weight, cos(angle) * halfWidth * ring.reach, sin(angle) * halfHeight * ring.reach)
            }
            from = to
        }
        val calm = settle(bodies.requireNoNulls(), width, height)
        return bodies.map { Spot(it!!.x, it.y, it.size) } to calm
    }

    /** A number from 0 to 1 that is always the same for the same person. */
    internal fun direction(id: String): Float {
        var hash = 0x811C9DC5.toInt()
        for (c in id) hash = (hash xor c.code) * 0x01000193
        return ((hash ushr 8) and 0xFFFF) / 65536f
    }

    /** Pushes apart what overlaps and keeps everything inside. False when some of the gaps can't be kept. */
    private fun settle(bodies: Array<Body>, width: Float, height: Float): Boolean {
        repeat(400) {
            var deepest = 0f
            for (i in bodies.indices) {
                val a = bodies[i]
                deepest = max(deepest, push(a, null))
                for (j in i + 1 until bodies.size) deepest = max(deepest, push(a, bodies[j]))
            }
            for (body in bodies) {
                val sides = max(0f, width / 2 - body.width / 2)
                val ends = max(0f, height / 2 - body.height / 2)
                body.x = body.x.coerceIn(-sides, sides)
                body.y = body.y.coerceIn(-ends, ends)
            }
            if (deepest <= 0.5f) return true
        }
        // The gap around each orb is part of its body: using it up is no overlap yet, and few names fill their room.
        var deepest = 0f
        for (i in bodies.indices) {
            deepest = max(deepest, depth(bodies[i], null))
            for (j in i + 1 until bodies.size) deepest = max(deepest, depth(bodies[i], bodies[j]))
        }
        return deepest <= GAP + 1f
    }

    private fun depth(a: Body, b: Body?): Float = min(
        (a.width + (b?.width ?: (CENTRE + GAP))) / 2 - abs(a.x - (b?.x ?: 0f)),
        (a.height + (b?.height ?: (CENTRE + GAP))) / 2 - abs(a.y - (b?.y ?: 0f)),
    )

    /** Moves two bodies apart and tells how deep they were in each other. */
    private fun push(a: Body, b: Body?): Float {
        val dx = a.x - (b?.x ?: 0f)
        val dy = a.y - (b?.y ?: 0f)
        val deepX = (a.width + (b?.width ?: (CENTRE + GAP))) / 2 - abs(dx)
        val deepY = (a.height + (b?.height ?: (CENTRE + GAP))) / 2 - abs(dy)
        if (deepX <= 0f || deepY <= 0f) return 0f
        val share = if (b == null) 1f else b.weight / (a.weight + b.weight)
        val rest = 1f - share
        if (deepX < deepY) {
            val by = deepX * if (dx < 0) -1 else 1
            a.x += by * share
            b?.let { it.x -= by * rest }
        } else {
            val by = deepY * if (dy < 0) -1 else 1
            a.y += by * share
            b?.let { it.y -= by * rest }
        }
        return min(deepX, deepY)
    }
}
