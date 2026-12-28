package io.github.ducanhdz208.orbit.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Where an orb floats: the middle of it and its name, seen from the middle of the field, and its size. All in dp. */
data class Spot(val x: Float, val y: Float, val size: Float)

/** Half the width and half the height of a line on which orbs stand. */
data class Path(val x: Float, val y: Float)

/**
 * Seats around the person: four large ones close by for who wrote last, up to six smaller ones further out. The seats never
 * move, and within a ring people keep their order, so that the eye finds everybody where they were.
 */
object Field {

    /** Below each orb stands a name. */
    const val LABEL = 26f
    const val LABEL_WIDTH = 96f
    const val CENTRE = 74f
    private const val GAP = 6f
    private const val NEAR = 4

    private class Plan(val width: Float, val height: Float) {
        // Larger screens get larger orbs, within reason.
        val scale = min(width / 360f, height / 560f).coerceIn(1f, 1.18f)
        val large = 84f * scale
        val small = 64f * scale
        val nearX = min(width * 0.32f, 170f)
        val nearY = max(height * 0.185f, (CENTRE + large) / 2 + LABEL + GAP)
        val farX = min(width / 2 - max(LABEL_WIDTH, small) / 2, 300f)
        val farY = height / 2 - small / 2 - LABEL
        val cornerY = min(farY * 0.6f, 250f).coerceAtLeast((large + small) / 2 + LABEL + GAP)

        fun seats(near: Int, far: Int): List<Spot> {
            fun orb(x: Float, y: Float, size: Float) = Spot(x, y + LABEL / 2, size) // the ring runs through the orb, not through its name
            val inner = listOf(orb(-nearX, 0f, large), orb(nearX, 0f, large), orb(0f, -nearY, large), orb(0f, nearY, large))
            val outer = listOf(
                orb(farX, -cornerY, small), orb(-farX, cornerY, small), orb(-farX, -cornerY, small), orb(farX, cornerY, small), orb(0f, -farY, small), orb(0f, farY, small),
            )
            return inner.take(near) + outer.take(far)
        }

        /** Too low for rings: everybody stands in a row. */
        fun row(count: Int): List<Spot> = List(count) { index ->
            val step = CENTRE / 2 + LABEL_WIDTH / 2 + GAP + index / 2 * (LABEL_WIDTH + GAP)
            Spot(if (index % 2 == 0) -step else step, 0f, small)
        }

        fun fits(spots: List<Spot>): Boolean = spots.withIndex().all { (i, a) ->
            abs(a.x) + max(a.size, LABEL_WIDTH) / 2 <= width / 2 + 0.5f && abs(a.y) + (a.size + LABEL) / 2 <= height / 2 + 0.5f &&
                spots.drop(i + 1).none { b -> abs(a.x - b.x) < (max(a.size, LABEL_WIDTH) + max(b.size, LABEL_WIDTH)) / 2 && abs(a.y - b.y) < (a.size + b.size) / 2 + LABEL } &&
                // The person in the middle has no name below.
                !(abs(a.x) < (max(a.size, LABEL_WIDTH) + CENTRE) / 2 && abs(a.y) < (a.size + LABEL + CENTRE) / 2)
        }

        val plan: List<Spot> = listOf(seats(4, 6), seats(4, 4), seats(4, 0)).firstOrNull(::fits)
            ?: (8 downTo 0).firstNotNullOf { count -> row(count).takeIf(::fits) }
    }

    /** How many orbs there are seats for. The others are in the list. */
    fun room(width: Float, height: Float): Int = Plan(width, height).plan.size

    /** One spot for each of [ids], which come closest first. */
    fun place(ids: List<String>, width: Float, height: Float): List<Spot> {
        val seats = Plan(width, height).plan
        val spots = arrayOfNulls<Spot>(min(ids.size, seats.size))
        for (ring in listOf(0 until min(NEAR, spots.size), NEAR until spots.size)) {
            ring.sortedBy { direction(ids[it]) }.forEachIndexed { seat, index -> spots[index] = seats[ring.first + seat] }
        }
        return spots.requireNoNulls().toList()
    }

    /** The lines behind the orbs, so that one sees who belongs to which ring. Only those on which somebody stands. */
    fun paths(count: Int, width: Float, height: Float): List<Path> {
        val plan = Plan(width, height)
        if (plan.plan.size < NEAR || plan.plan[0].size == plan.small) return emptyList()
        val near = Path(plan.nearX, plan.nearY)
        // The outer line goes through the corners and the two ends.
        val far = Path(plan.farX / sqrt(1 - (plan.cornerY / plan.farY).let { it * it }.coerceAtMost(0.8f)), plan.farY)
        return if (count > NEAR) listOf(near, far) else if (count > 0) listOf(near) else emptyList()
    }

    /** A number from 0 to 1 that is always the same for the same person. */
    internal fun direction(id: String): Float {
        var hash = 0x811C9DC5.toInt()
        for (c in id) hash = (hash xor c.code) * 0x01000193
        return ((hash ushr 8) and 0xFFFF) / 65536f
    }
}
